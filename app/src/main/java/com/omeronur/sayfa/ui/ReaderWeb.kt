package com.omeronur.sayfa.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.omeronur.sayfa.formats.HtmlBook
import org.jsoup.Jsoup
import java.io.ByteArrayInputStream

/** JS → Kotlin köprüsü. Çağrılar ana iş parçacığına aktarılır. */
class ReaderBridge(private val h: Events) {
    interface Events {
        fun position(fraction: Float, page: Int, pages: Int)
        fun nextChapter()
        fun prevChapter()
        fun toggleMenu()
        fun highlightTap(id: String)
        fun link(href: String)
    }

    private val main = Handler(Looper.getMainLooper())
    @JavascriptInterface fun onPosition(f: Double, page: Int, pages: Int) = main.post { h.position(f.toFloat(), page, pages) }.let { }
    @JavascriptInterface fun nextChapter() = main.post { h.nextChapter() }.let { }
    @JavascriptInterface fun prevChapter() = main.post { h.prevChapter() }.let { }
    @JavascriptInterface fun toggleMenu() = main.post { h.toggleMenu() }.let { }
    @JavascriptInterface fun onHighlightTap(id: String) = main.post { h.highlightTap(id) }.let { }
    @JavascriptInterface fun onLink(href: String) = main.post { h.link(href) }.let { }
}

/** Metin seçimi menüsüne Sayfa eylemlerini ekleyen WebView. */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class SayfaWebView(ctx: Context) : WebView(ctx) {
    /** (id, başlık) çiftleri; tıklanınca [onAction]. */
    var actions: List<Pair<Int, String>> = emptyList()
    var onAction: (Int) -> Unit = {}

    override fun startActionMode(callback: ActionMode.Callback, type: Int): ActionMode? =
        super.startActionMode(wrap(callback), type)

    override fun startActionMode(callback: ActionMode.Callback): ActionMode? =
        super.startActionMode(wrap(callback))

    private fun wrap(cb: ActionMode.Callback): ActionMode.Callback = object : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            val r = cb.onCreateActionMode(mode, menu)
            // Varsayılanlardan yalnızca Kopyala/Tümünü seç kalsın; bizimkiler başa
            for (i in menu.size() - 1 downTo 0) {
                val id = menu.getItem(i).itemId
                if (id != android.R.id.copy && id != android.R.id.selectAll) menu.removeItem(id)
            }
            actions.forEachIndexed { i, (id, title) -> menu.add(Menu.NONE, id, i, title).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS) }
            return r
        }
        override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = cb.onPrepareActionMode(mode, menu)
        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            if (actions.any { it.first == item.itemId }) { onAction(item.itemId); mode.finish(); return true }
            return cb.onActionItemClicked(mode, item)
        }
        override fun onDestroyActionMode(mode: ActionMode) = cb.onDestroyActionMode(mode)
        override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
            if (cb is ActionMode.Callback2) cb.onGetContentRect(mode, view, outRect) else super.onGetContentRect(mode, view, outRect)
        }
    }
}

/** Kitap kaynaklarını sanal "https://sayfa.book/" alanından sunar; bölümlere stil ve betik ekler. */
class BookClient(
    private val ctx: Context,
    private val book: HtmlBook,
    private val onLoaded: (WebView) -> Unit,
) : WebViewClient() {
    companion object { const val HOST = "sayfa.book"; const val BASE = "https://$HOST/" }

    private fun asset(name: String) = ctx.assets.open(name).use { it.readBytes() }

    override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? =
        try { serve(req) } catch (t: Throwable) {
            android.util.Log.e("Sayfa", "serve ${req.url}", t)
            WebResourceResponse("text/plain", "utf-8", 500, "Hata", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }

    private fun serve(req: WebResourceRequest): WebResourceResponse? {
        val u = req.url
        if (u.host != HOST) return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) // dış istek yok
        val path = u.path.orEmpty().removePrefix("/")
        if (path.startsWith("__sayfa/")) {
            val name = path.removePrefix("__sayfa/")
            return WebResourceResponse(if (name.endsWith(".css")) "text/css" else "text/javascript", "utf-8", ByteArrayInputStream(asset(name)))
        }
        val (bytes, mime) = book.resource(path) ?: return WebResourceResponse("text/plain", "utf-8", 404, "Yok", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        if (mime.contains("html")) {
            val doc = Jsoup.parse(String(bytes, Charsets.UTF_8), BASE + path)
            doc.head().appendElement("meta").attr("name", "viewport").attr("content", "width=device-width, initial-scale=1, maximum-scale=1")
            doc.head().appendElement("link").attr("rel", "stylesheet").attr("href", "${BASE}__sayfa/reader.css")
            doc.body().appendElement("script").attr("src", "${BASE}__sayfa/reader.js")
            doc.outputSettings().prettyPrint(false)
            return WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(doc.outerHtml().toByteArray()))
        }
        return WebResourceResponse(mime, null, ByteArrayInputStream(bytes))
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

    override fun onPageFinished(view: WebView, url: String?) = onLoaded(view)
}

package com.omeronur.sayfa.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.view.WindowManager
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.omeronur.sayfa.data.Book
import com.omeronur.sayfa.data.Bookmark
import com.omeronur.sayfa.data.Cloud
import com.omeronur.sayfa.data.Highlight
import com.omeronur.sayfa.data.Library
import com.omeronur.sayfa.data.Paragraphs
import com.omeronur.sayfa.data.Prefs
import com.omeronur.sayfa.data.ReadAloud
import com.omeronur.sayfa.data.ReadProfile
import com.omeronur.sayfa.data.ReadSession
import com.omeronur.sayfa.data.ReaderSettings
import com.omeronur.sayfa.data.SayfaDb
import com.omeronur.sayfa.data.Translate
import com.omeronur.sayfa.formats.HtmlBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** Ses tuşları (MainActivity'den): +1 ileri, −1 geri. */
val VolumeKeys = MutableSharedFlow<Int>(extraBufferCapacity = 4)

private const val ACT_HL = 1; private const val ACT_NOTE = 2; private const val ACT_TR = 3; private const val ACT_CARD = 4; private const val ACT_SHARE = 5

/** Okuyucu teması → WebView renkleri. */
fun readerColors(s: ReaderSettings, bookColor: Int): JSONObject {
    val hsv = FloatArray(3); android.graphics.Color.colorToHSV(bookColor, hsv)
    fun hex(c: Int) = String.format("#%06X", 0xFFFFFF and c)
    fun hsvC(sat: Float, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], sat, v))
    val sat = hsv[1].coerceIn(0.2f, 0.55f)
    val (bg2, bg, fg) = when (s.theme) {
        "sepia" -> Triple(0xFF241D15.toInt(), 0xFF1A1510.toInt(), 0xFFE3D3B8.toInt())
        "black" -> Triple(0xFF050505.toInt(), 0xFF000000.toInt(), 0xFFCFC9C1.toInt())
        "dim" -> Triple(0xFF2A2726.toInt(), 0xFF232120.toInt(), 0xFFDAD3C9.toInt())
        else -> Triple(hsvC(sat * 0.55f, 0.16f), hsvC(sat * 0.35f, 0.085f), 0xFFE6DFD6.toInt())
    }
    return JSONObject(s.toJson())
        .put("bg", hex(bg)).put("bg2", hex(bg2)).put("fg", hex(fg))
        .put("accent", hex(hsvC(sat * 0.6f, 0.9f))).put("muted", hex(0xFF9A93A0.toInt()))
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReaderScreen(bookId: String, onBack: () -> Unit, onOpenHighlights: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    val scope = rememberCoroutineScope()
    val db = remember { SayfaDb.get(ctx) }
    val book by db.books().observe(bookId).collectAsState(initial = null)
    val b = book ?: return

    val html: HtmlBook? by produceState<HtmlBook?>(null, b.id) {
        value = withContext(Dispatchers.IO) { runCatching { Library.open(File(b.path), b.format) }.getOrNull() }
    }
    DisposableEffect(html) { onDispose { html?.close() } }

    var settings by remember { mutableStateOf(Prefs.reader(ctx)) }
    var perBook by remember { mutableStateOf(false) }
    LaunchedEffect(b.id) {
        db.profiles().get(b.id)?.let { settings = ReaderSettings.fromJson(it); perBook = true }
    }
    fun saveSettings(s: ReaderSettings) {
        settings = s
        if (perBook) scope.launch { db.profiles().put(ReadProfile(b.id, s.toJson())) } else Prefs.setReader(ctx, s)
    }

    var chapter by remember { mutableIntStateOf(b.chapter) }
    var startFraction by remember { mutableFloatStateOf(b.offset) }
    var fraction by remember { mutableFloatStateOf(b.offset) }
    var page by remember { mutableIntStateOf(0) }
    var pages by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<String?>(null) } // toc | settings | search | tts | hl:<id> | sel | rsvp
    var web by remember { mutableStateOf<WebView?>(null) }
    var pendingFind by remember { mutableStateOf<String?>(null) }
    var selText by remember { mutableStateOf("") }
    var selCtx by remember { mutableStateOf("") }
    var selTranslation by remember { mutableStateOf<String?>(null) }

    // Çeviri: bölüm → (paragraf → çeviri)
    var translating by remember { mutableStateOf(false) }
    val trCache = remember { mutableStateMapOf<Int, Map<Int, String>>() }
    var trProgress by remember { mutableStateOf("") }

    val highlights by db.highlights().forBook(b.id).collectAsState(initial = emptyList())
    val bookmarks by db.bookmarks().forBook(b.id).collectAsState(initial = emptyList())
    val tts by ReadAloud.state.collectAsState()

    val chapters = html?.chapters.orEmpty()

    fun js(code: String, cb: ((String) -> Unit)? = null) = web?.evaluateJavascript(code) { r -> cb?.invoke(r) }
    fun unq(s: String): String = runCatching { JSONArray("[$s]").getString(0) }.getOrDefault("")

    fun savePosition() {
        if (chapters.isEmpty()) return
        val total = ((chapter + fraction) / chapters.size).coerceIn(0f, 1f)
        scope.launch {
            db.books().setPosition(b.id, chapter, fraction, total)
            db.books().get(b.id)?.let { Cloud.pushBook(it) }
        }
    }

    fun applyHighlights() {
        val arr = JSONArray()
        highlights.filter { it.chapter == chapter }.forEach { arr.put(JSONObject().put("id", it.id).put("text", it.text).put("color", it.color).put("note", it.note)) }
        js("Sayfa.highlights(${JSONObject.quote(arr.toString())})")
    }

    fun pushTranslations(map: Map<Int, String>) {
        val o = JSONObject(); map.forEach { (k, v) -> o.put(k.toString(), v) }
        o.put("__replace", settings.translateMode == "replace")
        js("Sayfa.translations(${JSONObject.quote(o.toString())})")
    }

    fun translateChapter() {
        val ch = chapter
        trCache[ch]?.let { pushTranslations(it); return }
        js("Sayfa.paragraphs()") { r ->
            val arr = runCatching { JSONArray(unq(r)) }.getOrNull() ?: return@js
            val list = (0 until arr.length()).map { arr.getString(it) }
            scope.launch {
                val acc = mutableMapOf<Int, String>()
                var done = 0
                trProgress = "0/${list.size}"
                Translate.many(list) { i, t ->
                    synchronized(acc) { acc[i] = t }
                    done++
                    trProgress = "$done/${list.size}"
                    if (done % 6 == 0 || done == list.size) {
                        val snap = synchronized(acc) { acc.toMap() }
                        web?.post { if (chapter == ch && translating) pushTranslations(snap) }
                    }
                }
                trCache[ch] = acc.toMap()
                trProgress = ""
            }
        }
    }

    fun loadChapter(i: Int, f: Float) {
        if (i !in chapters.indices) return
        chapter = i; startFraction = f; fraction = f
        web?.loadUrl(BookClient.BASE + chapters[i].href)
    }

    fun speak() {
        val h = html ?: return
        js("Sayfa.firstVisible()") { r ->
            val from = r.toIntOrNull() ?: 0
            scope.launch {
                val paras = withContext(Dispatchers.IO) {
                    h.resource(chapters[chapter].href)?.let { Paragraphs.of(String(it.first)) }.orEmpty()
                }
                val tr = trCache[chapter]
                val useTr = translating && tr != null
                val text = if (useTr) paras.mapIndexed { idx, p -> tr!![idx] ?: p } else paras
                ReadAloud.play(b.id, b.title, chapter, text, from, if (useTr) "tr" else (Translate.detected ?: b.language.ifBlank { null }), settings)
            }
        }
    }

    // Sesli okuma: bölüm bitince sıradakine geç ve devam et
    var continueTts by remember { mutableStateOf(false) }
    DisposableEffect(b.id) {
        ReadAloud.onChapterEnd = { id, ch -> if (id == b.id) web?.post { continueTts = true; loadChapter(ch + 1, 0f) } }
        onDispose { ReadAloud.onChapterEnd = null }
    }
    LaunchedEffect(tts.index, tts.chapter) { if (tts.bookId == b.id && tts.chapter == chapter && tts.index >= 0) js("Sayfa.speaking(${tts.index})") }

    fun onPosition(f: Float, p: Int, n: Int) {
        fraction = f; page = p; pages = n
        savePosition()
    }

    fun onLoaded() {
        val colors = readerColors(settings, b.color)
        js("Sayfa.apply(${JSONObject.quote(colors.toString())}); Sayfa.init($startFraction);")
        applyHighlights()
        if (translating) translateChapter()
        pendingFind?.let { q -> js("Sayfa.find(${JSONObject.quote(q)})"); pendingFind = null }
        if (continueTts) { continueTts = false; web?.postDelayed({ speak() }, 300) }
    }

    LaunchedEffect(settings) {
        js("Sayfa.apply(${JSONObject.quote(readerColors(settings, b.color).toString())})")
        val w = activity.window
        if (settings.keepScreenOn) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        w.attributes = w.attributes.apply { screenBrightness = if (settings.brightness < 0) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else settings.brightness }
    }
    LaunchedEffect(highlights) { applyHighlights() }
    LaunchedEffect(Unit) {
        VolumeKeys.collect { d -> if (settings.volumeKeys && sheet == null) js(if (d > 0) "Sayfa.next()" else "Sayfa.prev()") }
    }

    // Okuma süresi
    DisposableEffect(b.id) {
        val started = System.currentTimeMillis()
        onDispose {
            val sec = ((System.currentTimeMillis() - started) / 1000).toInt()
            if (sec >= 15) scope.launch(Dispatchers.IO) { db.sessions().insert(ReadSession(bookId = b.id, day = LocalDate.now().toString(), seconds = sec)) }
            val w = activity.window
            w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            w.attributes = w.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        }
    }

    fun addHighlight(color: String, note: String = "") {
        if (selText.isBlank()) return
        val h = Highlight(UUID.randomUUID().toString(), b.id, chapter, selText.take(2000), note, color)
        scope.launch { db.highlights().upsert(h); Cloud.pushHighlight(h, b.key) }
        js("Sayfa.clearSelection()")
    }

    fun onAction(id: Int) {
        js("Sayfa.selection()") { r ->
            val o = runCatching { JSONObject(unq(r)) }.getOrNull() ?: return@js
            selText = o.optString("text"); selCtx = o.optString("ctx")
            when (id) {
                ACT_HL -> addHighlight("yellow")
                ACT_NOTE -> sheet = "note"
                ACT_TR -> { selTranslation = null; sheet = "sel"; scope.launch { selTranslation = runCatching { Translate.one(selText) }.getOrElse { "Çevrilemedi: ${it.message}" } } }
                ACT_CARD -> sendToGelisio(ctx, selText)
                ACT_SHARE -> ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "“$selText”\n— ${b.title}${if (b.author.isNotBlank()) ", ${b.author}" else ""}"), "Paylaş"))
            }
        }
    }

    BackHandler {
        when {
            sheet != null -> sheet = null
            else -> { savePosition(); onBack() }
        }
    }

    val tint = Tint.of(b.color)
    SayfaTheme(tint) {
        Box(Modifier.fillMaxSize().background(Color(readerColors(settings, b.color).getString("bg").let { android.graphics.Color.parseColor(it) }))) {
            val h = html
            if (h != null) {
                AndroidView(
                    modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                    factory = { c ->
                        SayfaWebView(c).apply {
                            this.settings.javaScriptEnabled = true
                            this.settings.allowFileAccess = false
                            this.settings.setSupportZoom(false)
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false
                            actions = listOf(ACT_HL to "Vurgula", ACT_NOTE to "Not", ACT_TR to "Çevir", ACT_CARD to "Kart", ACT_SHARE to "Paylaş")
                            onAction = ::onAction
                            addJavascriptInterface(ReaderBridge(object : ReaderBridge.Events {
                                override fun position(fraction: Float, page: Int, pages: Int) = onPosition(fraction, page, pages)
                                override fun nextChapter() { if (chapter < chapters.lastIndex) loadChapter(chapter + 1, 0f) else sheet = "finish" }
                                override fun prevChapter() { if (chapter > 0) loadChapter(chapter - 1, 1f) }
                                override fun toggleMenu() { menu = !menu }
                                override fun highlightTap(id: String) { sheet = "hl:$id" }
                                override fun link(href: String) {
                                    if (href.startsWith("http")) runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(href))) }
                                    else {
                                        val target = href.substringBefore('#').substringAfterLast('/')
                                        chapters.indexOfFirst { it.href.substringAfterLast('/') == target }.takeIf { it >= 0 }?.let { loadChapter(it, 0f) }
                                    }
                                }
                            }), "Bridge")
                            webViewClient = BookClient(c, h) { onLoaded() }
                            web = this
                            if (chapters.isNotEmpty()) loadUrl(BookClient.BASE + chapters[chapter.coerceIn(0, chapters.lastIndex)].href)
                        }
                    },
                )
            } else {
                Text("Kitap açılıyor…", color = InkSoft, modifier = Modifier.align(Alignment.Center))
            }

            // Mavi ışık filtresi
            if (settings.warmth > 0.01f) Box(Modifier.fillMaxSize().background(Color(0xFFFF9A3C).copy(alpha = settings.warmth * 0.28f)))

            // İlerleme çizgisi ve sayfa bilgisi (altta, silik)
            if (!menu && chapters.isNotEmpty()) {
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 4.dp)) {
                    Text(chapters.getOrNull(chapter)?.title.orEmpty(), color = InkFaint.copy(alpha = 0.7f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(
                        (if (pages > 0) "$page/$pages · " else "") + "%${(((chapter + fraction) / chapters.size) * 100).toInt()}",
                        color = InkFaint.copy(alpha = 0.7f), fontSize = 11.sp,
                    )
                }
            }

            // Üst ve alt menü
            AnimatedVisibility(menu, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
                Row(
                    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                        .statusBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") { savePosition(); onBack() }
                    Column(Modifier.weight(1f)) {
                        Text(b.title, color = Ink, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(chapters.getOrNull(chapter)?.title.orEmpty(), color = InkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val marked = bookmarks.any { it.chapter == chapter && kotlin.math.abs(it.offset - fraction) < 0.02f }
                    RoundText(if (marked) "★" else "☆", highlighted = marked) {
                        val existing = bookmarks.firstOrNull { it.chapter == chapter && kotlin.math.abs(it.offset - fraction) < 0.02f }
                        scope.launch {
                            if (existing != null) db.bookmarks().delete(existing.id)
                            else db.bookmarks().upsert(Bookmark(UUID.randomUUID().toString(), b.id, chapter, fraction, "${chapters.getOrNull(chapter)?.title.orEmpty()} · %${(fraction * 100).toInt()}"))
                        }
                    }
                    RoundIcon(Icons.Filled.Search, "Ara") { sheet = "search" }
                }
            }
            AnimatedVisibility(menu, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
                Column(
                    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                        .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (chapters.size > 1) {
                        androidx.compose.material3.Slider(
                            value = ((chapter + fraction) / chapters.size).coerceIn(0f, 1f),
                            onValueChange = {},
                            onValueChangeFinished = {},
                            modifier = Modifier.fillMaxWidth(),
                            enabled = false,
                            colors = androidx.compose.material3.SliderDefaults.colors(disabledThumbColor = tint.accent, disabledActiveTrackColor = tint.accent),
                        )
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("☰ İçindekiler") { sheet = "toc" }
                        Pill(if (translating) "文A Orijinal" else "文A Çevir", translating) {
                            translating = !translating
                            if (translating) translateChapter() else js("Sayfa.clearTranslations()")
                        }
                        Pill(if (tts.playing && tts.bookId == b.id) "⏸ Durdur" else "🎧 Dinle", tts.playing && tts.bookId == b.id) {
                            if (tts.playing && tts.bookId == b.id) ReadAloud.pause() else speak()
                        }
                        Pill("⚡ Hızlı oku") { sheet = "rsvp" }
                        Pill("✎ Vurgular") { onOpenHighlights() }
                        Pill("Aa Ayarlar") { sheet = "settings" }
                    }
                    if (trProgress.isNotBlank()) Text("Çevriliyor $trProgress", color = InkSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }

            // Sayfalar
            when (val s = sheet) {
                "toc" -> TocSheet(html, chapter, bookmarks, highlights, onDismiss = { sheet = null }, onGo = { ch, f -> sheet = null; menu = false; loadChapter(ch, f) })
                "settings" -> SettingsSheet(settings, perBook, onPerBook = { on ->
                    perBook = on
                    scope.launch { if (on) db.profiles().put(ReadProfile(b.id, settings.toJson())) else { db.profiles().clear(b.id); settings = Prefs.reader(ctx) } }
                }, onChange = ::saveSettings, onDismiss = { sheet = null })
                "search" -> SearchSheet(html, onDismiss = { sheet = null }, onGo = { ch, q ->
                    sheet = null; menu = false
                    if (ch == chapter) js("Sayfa.find(${JSONObject.quote(q)})") else { pendingFind = q; loadChapter(ch, 0f) }
                })
                "rsvp" -> RsvpOverlay(html, chapter, settings.wpm, onWpm = { saveSettings(settings.copy(wpm = it)) }, onDismiss = { sheet = null })
                "sel" -> SelectionSheet(selText, selTranslation, onCard = { sendToGelisio(ctx, selText) }, onHighlight = { addHighlight("yellow"); sheet = null }, onDismiss = { sheet = null })
                "note" -> NoteDialog("", onSave = { n -> addHighlight("purple", n); sheet = null }, onDismiss = { sheet = null })
                "finish" -> FinishSheet(b, onDismiss = { sheet = null }, onSave = { rating, review ->
                    scope.launch {
                        val nb = b.copy(shelf = "bitti", rating = rating, review = review, finishedAt = System.currentTimeMillis(), progress = 1f)
                        db.books().update(nb); Cloud.pushBook(nb)
                    }
                    sheet = null
                })
                else -> if (s != null && s.startsWith("hl:")) {
                    val hl = highlights.firstOrNull { it.id == s.removePrefix("hl:") }
                    if (hl == null) sheet = null
                    else HighlightSheet(hl, onDismiss = { sheet = null }, onChange = { nh ->
                        scope.launch { db.highlights().upsert(nh); Cloud.pushHighlight(nh, b.key) }
                    }, onDelete = {
                        scope.launch { db.highlights().delete(hl.id); Cloud.deleteHighlight(hl.id) }; sheet = null
                    }, onCard = { sendToGelisio(ctx, hl.text) })
                }
            }
        }
    }
}

/** Seçili metni Gelisio'nun kelime kartı ekranına gönderir. */
fun sendToGelisio(ctx: android.content.Context, text: String) {
    val i = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
        .setComponent(ComponentName("com.plan.gelisio", "com.omeronur.gelisio.AddWordActivity"))
        .putExtra(Intent.EXTRA_PROCESS_TEXT, text)
    runCatching { ctx.startActivity(i) }.onFailure {
        android.widget.Toast.makeText(ctx, "Gelisio yüklü değil", android.widget.Toast.LENGTH_SHORT).show()
    }
}

@Suppress("unused")
private fun Book.progressText() = "%${(progress * 100).toInt()}"

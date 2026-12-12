package com.omeronur.sayfa.data

import android.app.Activity
import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Google Drive: kitapları listeler ve indirir (salt okunur izin). Giriş modundan bağımsızdır;
 * Google hesabıyla yetkilendirme ister.
 */
object Drive {
    data class File(val id: String, val name: String, val mime: String, val size: Long, val modified: String)

    private const val SCOPE = "https://www.googleapis.com/auth/drive.readonly"

    /** Yetki ister; kullanıcı onayı gerekiyorsa sonuçta pendingIntent döner. */
    suspend fun authorize(activity: Activity): AuthorizationResult =
        Identity.getAuthorizationClient(activity)
            .authorize(AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build())
            .await()

    private fun get(url: String, token: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("Authorization", "Bearer $token")
        c.connectTimeout = 10_000; c.readTimeout = 30_000
        if (c.responseCode == 401) error("Drive oturumu süresi doldu, tekrar bağlan")
        if (c.responseCode !in 200..299) error("Drive: HTTP ${c.responseCode}")
        return c
    }

    suspend fun list(token: String, query: String = ""): List<File> = withContext(Dispatchers.IO) {
        val exts = listOf("epub", "pdf", "fb2", "txt", "md", "docx", "cbz")
        val byName = exts.joinToString(" or ") { "name contains '.$it'" }
        val q = buildString {
            append("trashed = false and ($byName or mimeType = 'application/pdf' or mimeType = 'application/epub+zip')")
            if (query.isNotBlank()) append(" and name contains '${query.replace("'", "\\'")}'")
        }
        val url = "https://www.googleapis.com/drive/v3/files?pageSize=200&orderBy=modifiedTime%20desc" +
            "&fields=files(id,name,mimeType,size,modifiedTime)&q=" + URLEncoder.encode(q, "UTF-8")
        val c = get(url, token)
        val o = c.inputStream.bufferedReader().use { JSONObject(it.readText()) }.also { c.disconnect() }
        val a = o.optJSONArray("files") ?: return@withContext emptyList()
        (0 until a.length()).map { i ->
            val f = a.getJSONObject(i)
            File(f.getString("id"), f.getString("name"), f.optString("mimeType"), f.optString("size", "0").toLongOrNull() ?: 0, f.optString("modifiedTime"))
        }
    }

    suspend fun download(ctx: Context, token: String, f: File): Book = withContext(Dispatchers.IO) {
        val c = get("https://www.googleapis.com/drive/v3/files/${f.id}?alt=media", token)
        try { c.inputStream.use { Library.importStream(ctx, it, f.name, "drive:${f.id}") } } finally { c.disconnect() }
    }
}

/**
 * Ücretsiz kitap katalogları (OPDS). Varsayılan: Project Gutenberg (telif süresi dolmuş kitaplar).
 */
object Opds {
    data class Entry(val title: String, val author: String, val epub: String?, val cover: String?, val summary: String)

    const val GUTENBERG = "https://www.gutenberg.org/ebooks/search.opds/?query="

    suspend fun search(base: String, q: String): List<Entry> = withContext(Dispatchers.IO) {
        val url = if (base.endsWith("=")) base + URLEncoder.encode(q, "UTF-8") else base
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "Sayfa/1.0 (Android)")
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        val xml = try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
        val d = Jsoup.parse(xml, url, Parser.xmlParser())
        d.select("entry").mapNotNull { e ->
            val links = e.select("link")
            val epub = links.firstOrNull { it.attr("type").contains("epub") && it.attr("rel").contains("acquisition") }?.absUrl("href")
                ?: links.firstOrNull { it.attr("type").contains("epub") }?.absUrl("href")
            val cover = links.firstOrNull { it.attr("rel").contains("image") }?.absUrl("href")
            val title = e.selectFirst("title")?.text().orEmpty()
            if (title.isBlank()) null
            else Entry(title, e.select("author name").joinToString(", ") { it.text() }, epub?.ifBlank { null }, cover?.ifBlank { null },
                (e.selectFirst("summary") ?: e.selectFirst("content"))?.text().orEmpty().take(300))
        }
    }

    suspend fun download(ctx: Context, e: Entry): Book = withContext(Dispatchers.IO) {
        val c = URL(e.epub ?: error("Bu kitabın EPUB'ı yok")).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", "Sayfa/1.0 (Android)")
        c.instanceFollowRedirects = true
        try { c.inputStream.use { Library.importStream(ctx, it, e.title.take(80) + ".epub", "opds") } } finally { c.disconnect() }
    }
}

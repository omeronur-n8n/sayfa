package com.omeronur.sayfa.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.palette.graphics.Palette
import com.omeronur.sayfa.formats.Cbz
import com.omeronur.sayfa.formats.Epub
import com.omeronur.sayfa.formats.Fb2
import com.omeronur.sayfa.formats.HtmlBook
import com.omeronur.sayfa.formats.Meta
import com.omeronur.sayfa.formats.TextBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/** Kitap ekleme, açma ve silme. */
object Library {
    val supported = setOf("epub", "pdf", "txt", "md", "markdown", "html", "htm", "fb2", "docx", "cbz")

    private fun booksDir(ctx: Context) = File(ctx.filesDir, "books").apply { mkdirs() }
    private fun coversDir(ctx: Context) = File(ctx.filesDir, "covers").apply { mkdirs() }

    fun displayName(ctx: Context, uri: Uri): String =
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "kitap"

    fun formatOf(name: String, head: ByteArray): String? {
        val ext = name.substringAfterLast('.', "").lowercase().let { if (it == "markdown") "md" else if (it == "htm") "html" else it }
        if (ext in supported) return ext
        val h = String(head, 0, minOf(head.size, 64), Charsets.ISO_8859_1)
        return when {
            h.startsWith("%PDF") -> "pdf"
            h.startsWith("PK") && String(head, Charsets.ISO_8859_1).contains("epub") -> "epub"
            h.contains("<FictionBook") -> "fb2"
            else -> null
        }
    }

    /** Uri'den (dosya seçici, Paylaş, Drive) kitap ekler; zaten varsa mevcut kitabı döndürür. */
    suspend fun import(ctx: Context, uri: Uri, source: String = "local", nameHint: String? = null): Book = withContext(Dispatchers.IO) {
        val name = nameHint ?: displayName(ctx, uri)
        ctx.contentResolver.openInputStream(uri)?.use { importStream(ctx, it, name, source) } ?: error("Dosya açılamadı")
    }

    suspend fun importStream(ctx: Context, input: InputStream, name: String, source: String): Book = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val tmp = File(booksDir(ctx), "$id.tmp")
        tmp.outputStream().use { input.copyTo(it) }
        val head = tmp.inputStream().use { s -> ByteArray(4096).also { s.read(it) } }
        val format = formatOf(name, head) ?: run { tmp.delete(); error("Desteklenmeyen biçim: $name") }
        val key = keyOf(tmp)
        val db = SayfaDb.get(ctx).books()
        db.byKey(key)?.let { tmp.delete(); return@withContext it }
        val file = File(booksDir(ctx), "$id.$format")
        tmp.renameTo(file)

        val meta = runCatching { metaOf(format, file) }.getOrDefault(Meta(""))
        val cover = runCatching { coverOf(ctx, id, format, file, meta) }.getOrNull()
        val color = cover?.let { colorOf(it) } ?: autoColor(meta.title.ifBlank { name })
        val book = Book(
            id = id, key = key,
            title = meta.title.ifBlank { name.substringBeforeLast('.').replace('_', ' ') },
            author = meta.author, format = format, path = file.path, size = file.length(),
            coverPath = cover?.let { File(coversDir(ctx), "$id.jpg").path },
            color = color, language = meta.language, series = meta.series, source = source,
            totalUnits = runCatching { unitsOf(format, file) }.getOrDefault(0),
        )
        db.upsert(book)
        book
    }

    fun keyOf(f: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        f.inputStream().use { s ->
            val buf = ByteArray(1 shl 20)
            val n = s.read(buf)
            if (n > 0) md.update(buf, 0, n)
        }
        md.update(f.length().toString().toByteArray())
        return md.digest().joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun metaOf(format: String, f: File): Meta = when (format) {
        "epub" -> Epub(f).let { e -> e.meta().also { e.close() } }
        "fb2" -> Fb2(f).meta()
        "docx" -> TextBook.docxMeta(f)
        "html" -> Meta(org.jsoup.Jsoup.parse(f, null).title())
        else -> Meta("")
    }

    /** Bölüm ya da sayfa sayısı (ilerleme yüzdesi için). */
    private fun unitsOf(format: String, f: File): Int = when (format) {
        "pdf" -> ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use { r -> r.pageCount } }
        "cbz" -> Cbz(f).let { c -> c.pages.size.also { c.close() } }
        else -> open(f, format)?.let { b -> b.chapters.size.also { b.close() } } ?: 0
    }

    fun open(f: File, format: String): HtmlBook? = when (format) {
        "epub" -> Epub(f)
        "fb2" -> Fb2(f)
        "txt" -> TextBook.txt(f)
        "md" -> TextBook.markdown(f)
        "html" -> TextBook.html(f)
        "docx" -> TextBook.docx(f)
        else -> null
    }

    private fun coverOf(ctx: Context, id: String, format: String, f: File, meta: Meta): Bitmap? {
        val bmp: Bitmap? = when (format) {
            "epub", "fb2" -> meta.cover?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            "pdf" -> ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { r ->
                    r.openPage(0).use { p ->
                        val w = 480; val h = (w * p.height.toFloat() / p.width).toInt()
                        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(android.graphics.Color.WHITE)
                            p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                }
            }
            "cbz" -> Cbz(f).let { c -> c.page(0).also { c.close() } }?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            else -> null
        }
        if (bmp == null) return null
        val scale = 600f / maxOf(bmp.width, bmp.height)
        val small = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        File(coversDir(ctx), "$id.jpg").outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        return small
    }

    /** Kapağın baskın canlı rengi; yoksa koyu baskın renk. */
    fun colorOf(bmp: Bitmap): Int {
        val p = Palette.from(bmp).maximumColorCount(16).generate()
        return (p.vibrantSwatch ?: p.darkVibrantSwatch ?: p.mutedSwatch ?: p.dominantSwatch)?.rgb ?: 0xFF6E5A8A.toInt()
    }

    /** Kapaksız kitaplar için başlıktan türeyen sakin bir renk. */
    fun autoColor(seed: String): Int {
        val hue = (seed.hashCode().toLong() and 0xffff) % 360
        return android.graphics.Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.45f, 0.7f))
    }

    fun delete(ctx: Context, b: Book) {
        File(b.path).delete()
        b.coverPath?.let { File(it).delete() }
    }
}

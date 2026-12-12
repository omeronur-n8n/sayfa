package com.omeronur.sayfa.formats

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipFile

/** Bölüm: okuyucuda bir HTML sayfası. */
data class Chapter(val title: String, val href: String)

/** İçindekiler girişi (bölüm sırası + başlık + derinlik). */
data class TocItem(val title: String, val chapter: Int, val depth: Int = 0)

data class Meta(
    val title: String,
    val author: String = "",
    val language: String = "",
    val cover: ByteArray? = null,
    val series: String = "",
)

/**
 * HTML tabanlı kitaplar (EPUB, FB2, DOCX, TXT, MD, HTML) okuyucuya aynı arayüzle sunulur:
 * bölüm listesi + yol → bayt (WebView bu yolları sanal bir alan adından ister).
 */
interface HtmlBook {
    val chapters: List<Chapter>
    val toc: List<TocItem>
    fun resource(path: String): Pair<ByteArray, String>?
    fun close() {}
}

fun mimeOf(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
    "xhtml", "xht" -> "application/xhtml+xml"
    "html", "htm" -> "text/html"
    "css" -> "text/css"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "svg" -> "image/svg+xml"
    "webp" -> "image/webp"
    "ttf" -> "font/ttf"
    "otf" -> "font/otf"
    "woff" -> "font/woff"
    "woff2" -> "font/woff2"
    else -> "application/octet-stream"
}

private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

// ================================================================================================
// EPUB
// ================================================================================================

class Epub(file: File) : HtmlBook {
    private val zip = ZipFile(file)
    private val opfPath: String
    private val base: String
    private val opf: Document
    private val manifest: Map<String, Pair<String, String>> // id → (href, media-type)
    override val chapters: List<Chapter>
    override val toc: List<TocItem>

    init {
        val container = read("META-INF/container.xml")?.let { Jsoup.parse(String(it), "", Parser.xmlParser()) }
        opfPath = container?.selectFirst("rootfile")?.attr("full-path")
            ?: zip.entries().asSequence().firstOrNull { it.name.endsWith(".opf") }?.name
            ?: error("EPUB içinde OPF bulunamadı")
        base = opfPath.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        opf = Jsoup.parse(String(read(opfPath)!!), "", Parser.xmlParser())
        manifest = opf.select("manifest > item").associate { it.attr("id") to (norm(base + it.attr("href")) to it.attr("media-type")) }
        val spine = opf.select("spine > itemref").filter { it.attr("linear") != "no" }.mapNotNull { manifest[it.attr("idref")]?.first }
        val navTitles = readToc()
        chapters = spine.mapIndexed { i, href -> Chapter(navTitles[href] ?: "Bölüm ${i + 1}", href) }
        toc = readTocItems(spine)
    }

    private fun norm(p: String): String {
        val parts = ArrayDeque<String>()
        URLDecoder.decode(p.substringBefore('#'), "UTF-8").split('/').forEach { s ->
            when (s) { "", "." -> Unit; ".." -> parts.removeLastOrNull(); else -> parts.addLast(s) }
        }
        return parts.joinToString("/")
    }

    private fun read(path: String): ByteArray? = zip.getEntry(path)?.let { e -> zip.getInputStream(e).use { it.readBytes() } }

    override fun resource(path: String): Pair<ByteArray, String>? {
        val p = norm(path)
        val bytes = read(p) ?: return null
        val type = manifest.values.firstOrNull { it.first == p }?.second?.takeIf { it.isNotBlank() } ?: mimeOf(p)
        return bytes to type
    }

    /** href → başlık (nav.xhtml ya da toc.ncx). */
    private fun readToc(): Map<String, String> = rawToc().associate { (title, href, _) -> href to title }.let { m ->
        // Aynı dosyaya işaret eden ilk başlık kalsın
        val out = LinkedHashMap<String, String>()
        rawToc().forEach { (t, h, _) -> out.putIfAbsent(h, t) }
        out.ifEmpty { m }
    }

    private var tocCache: List<Triple<String, String, Int>>? = null

    private fun rawToc(): List<Triple<String, String, Int>> {
        tocCache?.let { return it }
        val out = mutableListOf<Triple<String, String, Int>>()
        val nav = opf.select("manifest > item").firstOrNull { it.attr("properties").split(' ').contains("nav") }
        if (nav != null) {
            val navPath = norm(base + nav.attr("href"))
            val navBase = navPath.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
            read(navPath)?.let { bytes ->
                val d = Jsoup.parse(String(bytes))
                val tocNav = d.select("nav").firstOrNull { it.attr("epub:type") == "toc" || it.attr("role") == "doc-toc" } ?: d.selectFirst("nav")
                tocNav?.select("a[href]")?.forEach { a ->
                    out += Triple(a.text().trim(), norm(navBase + a.attr("href")), a.parents().count { it.tagName() == "ol" } - 1)
                }
            }
        }
        if (out.isEmpty()) {
            val ncxId = opf.selectFirst("spine")?.attr("toc")
            val ncx = manifest[ncxId]?.first ?: manifest.values.firstOrNull { it.second.contains("ncx") }?.first
            ncx?.let { read(it) }?.let { bytes ->
                val ncxBase = ncx.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
                Jsoup.parse(String(bytes), "", Parser.xmlParser()).select("navPoint").forEach { np ->
                    val t = np.selectFirst("navLabel text")?.text()?.trim().orEmpty()
                    val src = np.selectFirst("content")?.attr("src").orEmpty()
                    if (t.isNotBlank() && src.isNotBlank()) out += Triple(t, norm(ncxBase + src), np.parents().count { it.tagName() == "navPoint" })
                }
            }
        }
        tocCache = out
        return out
    }

    private fun readTocItems(spine: List<String>): List<TocItem> =
        rawToc().mapNotNull { (t, h, d) -> spine.indexOf(h).takeIf { it >= 0 }?.let { TocItem(t, it, d.coerceAtLeast(0)) } }
            .ifEmpty { spine.indices.map { TocItem("Bölüm ${it + 1}", it) } }

    fun meta(): Meta {
        val md = opf.selectFirst("metadata")
        val title = md?.selectFirst("dc|title, title")?.text()?.trim().orEmpty()
        val author = md?.select("dc|creator, creator")?.joinToString(", ") { it.text().trim() }.orEmpty()
        val lang = md?.selectFirst("dc|language, language")?.text()?.trim().orEmpty()
        val series = md?.selectFirst("meta[name=calibre:series]")?.attr("content")
            ?: md?.selectFirst("meta[property=belongs-to-collection]")?.text().orEmpty()
        // Kapak: EPUB3 properties=cover-image, EPUB2 meta name=cover
        val coverId = opf.select("manifest > item").firstOrNull { it.attr("properties").split(' ').contains("cover-image") }?.attr("id")
            ?: md?.selectFirst("meta[name=cover]")?.attr("content")
        val coverHref = manifest[coverId]?.first
            ?: manifest.values.firstOrNull { it.second.startsWith("image") && it.first.contains("cover", true) }?.first
        return Meta(title, author, lang, coverHref?.let { read(it) }, series)
    }

    override fun close() = zip.close()
}

// ================================================================================================
// FB2 (XML): bölümler <section>, resimler base64 <binary>
// ================================================================================================

class Fb2(file: File) : HtmlBook {
    private val doc = Jsoup.parse(file.readText(charset(file)), "", Parser.xmlParser())
    private val binaries = doc.select("binary").associate { it.attr("id") to (it.text() to it.attr("content-type")) }
    private val htmls: List<String>
    override val chapters: List<Chapter>
    override val toc: List<TocItem>

    private fun charset(f: File): java.nio.charset.Charset {
        val head = f.inputStream().use { s -> ByteArray(200).also { s.read(it) } }.toString(Charsets.ISO_8859_1)
        return Regex("encoding=\"([^\"]+)\"").find(head)?.groupValues?.get(1)?.let { runCatching { charset(it) }.getOrNull() } ?: Charsets.UTF_8
    }

    init {
        val body = doc.select("body").firstOrNull { !it.hasAttr("name") } ?: doc.selectFirst("body")
        val sections = body?.children()?.filter { it.tagName() == "section" }.orEmpty().ifEmpty { listOfNotNull(body) }
        htmls = sections.map { convert(it) }
        chapters = sections.mapIndexed { i, s -> Chapter(s.selectFirst("title")?.text()?.trim()?.ifBlank { null } ?: "Bölüm ${i + 1}", "ch$i.xhtml") }
        toc = chapters.mapIndexed { i, c -> TocItem(c.title, i) }
    }

    private fun convert(el: org.jsoup.nodes.Element): String {
        val sb = StringBuilder()
        fun walk(e: org.jsoup.nodes.Element) {
            for (c in e.children()) when (c.tagName()) {
                "title" -> sb.append("<h2>").append(esc(c.text())).append("</h2>")
                "subtitle" -> sb.append("<h3>").append(esc(c.text())).append("</h3>")
                "p" -> sb.append("<p>").append(esc(c.text())).append("</p>")
                "empty-line" -> sb.append("<br/>")
                "epigraph", "cite" -> { sb.append("<blockquote>"); walk(c); sb.append("</blockquote>") }
                "poem", "stanza" -> { sb.append("<div class=\"poem\">"); walk(c); sb.append("</div>") }
                "v" -> sb.append("<p class=\"verse\">").append(esc(c.text())).append("</p>")
                "image" -> {
                    val href = c.attributes().firstOrNull { it.key.endsWith("href") }?.value?.removePrefix("#")
                    if (href != null) sb.append("<img src=\"img/").append(href).append("\"/>")
                }
                else -> walk(c)
            }
        }
        walk(el)
        return "<html><head><meta charset=\"utf-8\"/></head><body>$sb</body></html>"
    }

    override fun resource(path: String): Pair<ByteArray, String>? {
        Regex("ch(\\d+)\\.xhtml").matchEntire(path)?.let { m -> return htmls[m.groupValues[1].toInt()].toByteArray() to "text/html" }
        if (path.startsWith("img/")) {
            val b = binaries[path.removePrefix("img/")] ?: return null
            return android.util.Base64.decode(b.first, android.util.Base64.DEFAULT) to b.second
        }
        return null
    }

    fun meta(): Meta {
        val ti = doc.selectFirst("description title-info")
        val title = ti?.selectFirst("book-title")?.text().orEmpty()
        val author = ti?.select("author")?.joinToString(", ") { a ->
            listOf("first-name", "middle-name", "last-name").mapNotNull { a.selectFirst(it)?.text() }.joinToString(" ")
        }.orEmpty()
        val cover = ti?.selectFirst("coverpage image")?.attributes()?.firstOrNull { it.key.endsWith("href") }?.value?.removePrefix("#")
            ?.let { binaries[it] }?.let { android.util.Base64.decode(it.first, android.util.Base64.DEFAULT) }
        return Meta(title, author, ti?.selectFirst("lang")?.text().orEmpty(), cover, ti?.selectFirst("sequence")?.attr("name").orEmpty())
    }
}

// ================================================================================================
// Tek parça metin biçimleri: TXT, MD, HTML, DOCX → uzunsa ~25.000 karakterlik bölümlere bölünür
// ================================================================================================

class TextBook(private val htmls: List<String>, titles: List<String>, private val images: Map<String, Pair<ByteArray, String>> = emptyMap()) : HtmlBook {
    override val chapters = htmls.indices.map { Chapter(titles.getOrNull(it) ?: "Bölüm ${it + 1}", "ch$it.html") }
    override val toc = chapters.mapIndexed { i, c -> TocItem(c.title, i) }

    override fun resource(path: String): Pair<ByteArray, String>? {
        Regex("ch(\\d+)\\.html").matchEntire(path)?.let { m -> return htmls[m.groupValues[1].toInt()].toByteArray() to "text/html" }
        return images[path]
    }

    companion object {
        private fun wrap(body: String) = "<html><head><meta charset=\"utf-8\"/></head><body>$body</body></html>"

        /** Paragraf listesini bölümlere ayırır; başlık satırları bölüm başı olur. */
        private fun split(paras: List<String>, headingOf: (String) -> String?): TextBook {
            val htmls = mutableListOf<String>()
            val titles = mutableListOf<String>()
            val sb = StringBuilder()
            var title: String? = null
            var len = 0
            fun flush() {
                if (sb.isNotEmpty()) { htmls += wrap(sb.toString()); titles += title ?: "Bölüm ${htmls.size}" }
                sb.clear(); len = 0; title = null
            }
            paras.forEach { p ->
                val h = headingOf(p)
                if (h != null && len > 2000) flush()
                if (h != null && title == null) title = h
                if (len > 25_000) flush()
                sb.append(p); len += p.length
            }
            flush()
            if (htmls.isEmpty()) { htmls += wrap("<p></p>"); titles += "Bölüm 1" }
            return TextBook(htmls, titles)
        }

        fun txt(file: File): TextBook {
            val raw = file.readBytes()
            val text = runCatching { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(raw)).toString() }
                .getOrElse { String(raw, charset("windows-1254")) } // Türkçe eski kodlama
            val paras = text.replace("\r\n", "\n").split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
            val heading = Regex("^(bölüm|chapter|kısım|part|глава)\\s+\\S+.*", RegexOption.IGNORE_CASE)
            return split(paras.map { p ->
                if (p.length < 80 && heading.matches(p)) "<h2>${esc(p)}</h2>" else "<p>${esc(p).replace("\n", "<br/>")}</p>"
            }) { h -> Regex("^<h2>(.*)</h2>$").find(h)?.groupValues?.get(1) }
        }

        fun markdown(file: File): TextBook {
            val blocks = file.readText().replace("\r\n", "\n").split(Regex("\n\\s*\n"))
            fun inline(s: String) = esc(s)
                .replace(Regex("\\*\\*(.+?)\\*\\*"), "<b>$1</b>")
                .replace(Regex("(?<![*])\\*(?![*])(.+?)\\*"), "<i>$1</i>")
                .replace(Regex("`(.+?)`"), "<code>$1</code>")
                .replace(Regex("\\[(.+?)]\\((.+?)\\)"), "<a href=\"$2\">$1</a>")
            val html = blocks.map { b ->
                val t = b.trim()
                when {
                    t.startsWith("#") -> { val lvl = t.takeWhile { it == '#' }.length.coerceIn(1, 4); "<h$lvl>${inline(t.drop(lvl).trim())}</h$lvl>" }
                    t.startsWith(">") -> "<blockquote>${inline(t.lines().joinToString(" ") { it.removePrefix(">").trim() })}</blockquote>"
                    t.lines().all { it.trimStart().startsWith("- ") || it.trimStart().startsWith("* ") } ->
                        "<ul>" + t.lines().joinToString("") { "<li>${inline(it.trimStart().drop(2))}</li>" } + "</ul>"
                    t.startsWith("```") -> "<pre>${esc(t.removePrefix("```").removeSuffix("```"))}</pre>"
                    else -> "<p>${inline(t).replace("\n", "<br/>")}</p>"
                }
            }
            return split(html) { h -> Regex("^<h[12]>(.*)</h[12]>$").find(h)?.groupValues?.get(1)?.let { Jsoup.parse(it).text() } }
        }

        fun html(file: File): TextBook {
            val d = Jsoup.parse(file, null)
            d.select("script, style, nav, iframe").remove()
            val title = d.title()
            return TextBook(listOf(wrap(d.body().html())), listOf(title.ifBlank { "Belge" }))
        }

        /** DOCX: word/document.xml paragrafları; başlık stilleri bölüm başı olur. Resimler atlanır. */
        fun docx(file: File): TextBook {
            ZipFile(file).use { z ->
                val xml = z.getInputStream(z.getEntry("word/document.xml")).use { String(it.readBytes()) }
                val d = Jsoup.parse(xml, "", Parser.xmlParser())
                val paras = d.select("w|p").mapNotNull { p ->
                    val text = p.select("w|t").joinToString("") { it.text() }
                    if (text.isBlank()) return@mapNotNull null
                    val style = p.selectFirst("w|pStyle")?.attr("w:val").orEmpty()
                    if (style.startsWith("Heading", true) || style.startsWith("Başlık", true) || style == "Title")
                        "<h2>${esc(text)}</h2>" else "<p>${esc(text)}</p>"
                }
                return split(paras) { h -> Regex("^<h2>(.*)</h2>$").find(h)?.groupValues?.get(1) }
            }
        }

        fun docxMeta(file: File): Meta = runCatching {
            ZipFile(file).use { z ->
                val core = z.getEntry("docProps/core.xml")?.let { e -> z.getInputStream(e).use { String(it.readBytes()) } } ?: return@use Meta("")
                val d = Jsoup.parse(core, "", Parser.xmlParser())
                Meta(d.selectFirst("dc|title")?.text().orEmpty(), d.selectFirst("dc|creator")?.text().orEmpty())
            }
        }.getOrDefault(Meta(""))
    }
}

// ================================================================================================
// CBZ (çizgi roman): zip içindeki resimler sayfa olarak
// ================================================================================================

class Cbz(file: File) {
    private val zip = ZipFile(file)
    val pages: List<String> = zip.entries().asSequence().map { it.name }
        .filter { n -> n.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png", "webp", "gif") && !n.startsWith("__MACOSX") }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it }).toList()

    fun page(i: Int): ByteArray? = pages.getOrNull(i)?.let { n -> zip.getInputStream(zip.getEntry(n)).use { it.readBytes() } }
    fun close() = zip.close()
}

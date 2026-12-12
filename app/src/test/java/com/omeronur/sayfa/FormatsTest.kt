package com.omeronur.sayfa

import com.omeronur.sayfa.formats.Epub
import com.omeronur.sayfa.formats.Fb2
import com.omeronur.sayfa.formats.TextBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FormatsTest {
    private fun zip(f: File, entries: Map<String, String>) = ZipOutputStream(f.outputStream()).use { z ->
        entries.forEach { (k, v) -> z.putNextEntry(ZipEntry(k)); z.write(v.toByteArray()); z.closeEntry() }
    }

    @Test fun epub() {
        val f = File.createTempFile("sayfa", ".epub")
        zip(f, mapOf(
            "mimetype" to "application/epub+zip",
            "META-INF/container.xml" to """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>""",
            "OEBPS/content.opf" to """<package xmlns:dc="http://purl.org/dc/elements/1.1/"><metadata><dc:title>Deneme Kitap</dc:title><dc:creator>Yazar Adı</dc:creator><dc:language>tr</dc:language></metadata>
                <manifest><item id="c1" href="Text/ch%201.xhtml" media-type="application/xhtml+xml"/><item id="c2" href="Text/ch2.xhtml" media-type="application/xhtml+xml"/>
                <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="c1"/><itemref idref="c2"/></spine></package>""",
            "OEBPS/nav.xhtml" to """<html><body><nav epub:type="toc"><ol><li><a href="Text/ch%201.xhtml">Birinci</a></li><li><a href="Text/ch2.xhtml#x">İkinci</a></li></ol></nav></body></html>""",
            "OEBPS/Text/ch 1.xhtml" to "<html><body><p>Merhaba dünya</p></body></html>",
            "OEBPS/Text/ch2.xhtml" to "<html><body><p>İki</p></body></html>",
        ))
        val e = Epub(f)
        assertEquals(2, e.chapters.size)
        println("EPUB chapters=" + e.chapters + " toc=" + e.toc + " meta=" + e.meta())
        assertEquals("Deneme Kitap", e.meta().title)
        val r = e.resource(e.chapters[0].href)
        assertTrue(r != null && String(r.first).contains("Merhaba"))
        assertEquals(2, e.toc.size)
    }

    @Test fun fb2() {
        val f = File.createTempFile("sayfa", ".fb2")
        f.writeText("""<?xml version="1.0" encoding="utf-8"?><FictionBook><description><title-info><book-title>FB Kitap</book-title><author><first-name>Ali</first-name><last-name>Veli</last-name></author></title-info></description>
            <body><section><title><p>Bölüm 1</p></title><p>Metin <emphasis>vurgulu</emphasis></p></section><section><title><p>Bölüm 2</p></title><p>Son</p></section></body></FictionBook>""")
        val b = Fb2(f)
        println("FB2 chapters=" + b.chapters + " meta=" + b.meta())
        assertEquals(2, b.chapters.size)
        assertTrue(String(b.resource(b.chapters[0].href)!!.first).contains("vurgulu"))
    }

    @Test fun markdownAndTxt() {
        val f = File.createTempFile("sayfa", ".md"); f.writeText("# Başlık\n\nParagraf **kalın**.\n\n## Alt\n\nİkinci")
        val m = TextBook.markdown(f)
        println("MD chapters=" + m.chapters)
        assertTrue(String(m.resource(m.chapters[0].href)!!.first).contains("Paragraf"))
        val t = File.createTempFile("sayfa", ".txt"); t.writeText("satır bir\n\nsatır iki ".repeat(4000))
        val tb = TextBook.txt(t)
        println("TXT chapters=" + tb.chapters.size)
        assertTrue(tb.chapters.size > 1)
    }

    @Test fun docx() {
        val f = File.createTempFile("sayfa", ".docx")
        zip(f, mapOf("word/document.xml" to """<w:document xmlns:w="w"><w:body><w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Başlık</w:t></w:r></w:p><w:p><w:r><w:t>Gövde metni</w:t></w:r></w:p></w:body></w:document>"""))
        val d = TextBook.docx(f)
        println("DOCX chapters=" + d.chapters)
        assertTrue(String(d.resource(d.chapters[0].href)!!.first).contains("Gövde"))
    }
}

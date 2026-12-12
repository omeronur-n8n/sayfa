package com.omeronur.sayfa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omeronur.sayfa.data.Book
import com.omeronur.sayfa.data.Bookmark
import com.omeronur.sayfa.data.Highlight
import com.omeronur.sayfa.data.Paragraphs
import com.omeronur.sayfa.data.ReadAloud
import com.omeronur.sayfa.data.ReaderSettings
import com.omeronur.sayfa.data.Translate
import com.omeronur.sayfa.formats.HtmlBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val HL_COLORS = listOf("yellow" to Color(0xFFFFD666), "green" to Color(0xFF6EE7B7), "blue" to Color(0xFF7DB4FF), "pink" to Color(0xFFFF80AB), "purple" to Color(0xFFBE96FF))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF17141A),
        contentColor = Ink,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 16.dp), content = content)
    }
}

// ---------------------------------------------------------------------------------------------
// İçindekiler · yer imleri · vurgular
// ---------------------------------------------------------------------------------------------

@Composable
fun TocSheet(book: HtmlBook?, current: Int, bookmarks: List<Bookmark>, highlights: List<Highlight>, onDismiss: () -> Unit, onGo: (Int, Float) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    Sheet(onDismiss) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("İçindekiler", tab == 0) { tab = 0 }
            Pill("Yer imleri (${bookmarks.size})", tab == 1) { tab = 1 }
            Pill("Vurgular (${highlights.size})", tab == 2) { tab = 2 }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(Modifier.heightIn(max = 520.dp)) {
            when (tab) {
                0 -> items(book?.toc.orEmpty()) { t ->
                    Text(
                        t.title, color = if (t.chapter == current) LocalTint.current.accent else Ink,
                        fontWeight = if (t.chapter == current) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.fillMaxWidth().clickable { onGo(t.chapter, 0f) }.padding(start = (t.depth * 16).dp, top = 10.dp, bottom = 10.dp),
                    )
                }
                1 -> items(bookmarks) { m ->
                    Text("★ ${m.label}", color = Ink, modifier = Modifier.fillMaxWidth().clickable { onGo(m.chapter, m.offset) }.padding(vertical = 10.dp))
                }
                else -> items(highlights) { h ->
                    Row(Modifier.fillMaxWidth().clickable { onGo(h.chapter, 0f) }.padding(vertical = 8.dp)) {
                        Box(Modifier.size(width = 4.dp, height = 36.dp).background(HL_COLORS.firstOrNull { it.first == h.color }?.second ?: Color.Yellow, RoundedCornerShape(2.dp)))
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(h.text, color = Ink, maxLines = 3, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                            if (h.note.isNotBlank()) Text("✎ ${h.note}", color = InkSoft, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Okuma ayarları
// ---------------------------------------------------------------------------------------------

@Composable
fun SettingsSheet(s: ReaderSettings, perBook: Boolean, onPerBook: (Boolean) -> Unit, onChange: (ReaderSettings) -> Unit, onDismiss: () -> Unit) {
    Sheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 600.dp)) {
            Section("Tema")
            Row(Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("cover" to "Kapak rengi", "sepia" to "Sepya", "dim" to "Loş", "black" to "Siyah").forEach { (k, l) -> Pill(l, s.theme == k) { onChange(s.copy(theme = k)) } }
            }
            Section("Yazı tipi")
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("serif" to "Tırnaklı", "sans" to "Düz", "mono" to "Eşaralık").forEach { (k, l) -> Pill(l, s.font == k) { onChange(s.copy(font = k)) } }
            }
            SliderRow("Boyut", s.fontSize.toFloat(), 13f..34f, "${s.fontSize}") { onChange(s.copy(fontSize = it.toInt())) }
            SliderRow("Satır aralığı", s.lineHeight, 1.2f..2.3f, String.format("%.2f", s.lineHeight)) { onChange(s.copy(lineHeight = it)) }
            SliderRow("Kenar boşluğu", s.margin.toFloat(), 6f..56f, "${s.margin}") { onChange(s.copy(margin = it.toInt())) }
            SliderRow("Mavi ışık filtresi", s.warmth, 0f..0.5f, "%${(s.warmth * 200).toInt()}") { onChange(s.copy(warmth = it)) }
            ToggleRow("Sistem parlaklığı", s.brightness < 0) { onChange(s.copy(brightness = if (it) -1f else 0.4f)) }
            if (s.brightness >= 0) SliderRow("Parlaklık", s.brightness, 0.01f..1f, "%${(s.brightness * 100).toInt()}") { onChange(s.copy(brightness = it)) }
            Section("Düzen", Modifier.padding(top = 10.dp))
            ToggleRow("Sayfa çevirerek oku (kapalıysa kaydır)", s.paged) { onChange(s.copy(paged = it)) }
            ToggleRow("Yatayda iki sütun", s.twoColumns) { onChange(s.copy(twoColumns = it)) }
            ToggleRow("İki yana yasla", s.justify) { onChange(s.copy(justify = it)) }
            ToggleRow("Heceleyerek böl", s.hyphenate) { onChange(s.copy(hyphenate = it)) }
            ToggleRow("Yayıncı biçimlerini sadeleştir", s.ignoreStyles) { onChange(s.copy(ignoreStyles = it)) }
            ToggleRow("Sayfa geçiş animasyonu", s.animation) { onChange(s.copy(animation = it)) }
            ToggleRow("Ses tuşlarıyla sayfa çevir", s.volumeKeys) { onChange(s.copy(volumeKeys = it)) }
            ToggleRow("Ekranı açık tut", s.keepScreenOn) { onChange(s.copy(keepScreenOn = it)) }
            Section("Çeviri", Modifier.padding(top = 10.dp))
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Altında (iki dilli)", s.translateMode == "below") { onChange(s.copy(translateMode = "below")) }
                Pill("Yerine", s.translateMode == "replace") { onChange(s.copy(translateMode = "replace")) }
            }
            Section("Sesli okuma", Modifier.padding(top = 10.dp))
            SliderRow("Hız", s.ttsRate, 0.5f..2f, String.format("%.1fx", s.ttsRate)) { onChange(s.copy(ttsRate = it)) }
            SliderRow("Ses perdesi", s.ttsPitch, 0.6f..1.5f, String.format("%.1f", s.ttsPitch)) { onChange(s.copy(ttsPitch = it)) }
            SleepTimerRow()
            Spacer(Modifier.height(6.dp))
            ToggleRow("Bu ayarları yalnızca bu kitap için kullan", perBook, onPerBook)
        }
    }
}

@Composable
private fun SleepTimerRow() {
    var left by remember { mutableIntStateOf(ReadAloud.sleepLeftMin()) }
    Row(Modifier.padding(vertical = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Uyku zamanlayıcısı", color = InkSoft, fontSize = 14.sp)
        listOf(0, 10, 20, 30, 60).forEach { m ->
            Pill(if (m == 0) "Kapalı" else "$m dk", (left == 0 && m == 0) || (m > 0 && left in (m - 1)..m)) { ReadAloud.sleepIn(m); left = m }
        }
    }
}

@Composable
fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, onChange: (Float) -> Unit) {
    Column(Modifier.padding(vertical = 2.dp)) {
        Row { Text(label, color = InkSoft, fontSize = 14.sp, modifier = Modifier.weight(1f)); Text(shown, color = Ink, fontSize = 14.sp) }
        Slider(value, onChange, valueRange = range, colors = SliderDefaults.colors(thumbColor = LocalTint.current.accent, activeTrackColor = LocalTint.current.accent))
    }
}

@Composable
fun ToggleRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(on, onChange, colors = SwitchDefaults.colors(checkedTrackColor = LocalTint.current.accent, checkedThumbColor = Ink))
    }
}

// ---------------------------------------------------------------------------------------------
// Kitapta arama
// ---------------------------------------------------------------------------------------------

@Composable
fun SearchSheet(book: HtmlBook?, onDismiss: () -> Unit, onGo: (Int, String) -> Unit) {
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Triple<Int, String, String>>?>(null) }
    val scope = rememberCoroutineScope()
    Sheet(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(q, { q = it }, placeholder = { Text("Kitapta ara") }, singleLine = true, colors = fieldColors(), shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f))
            Spacer(Modifier.size(8.dp))
            Button("Ara", enabled = q.trim().length >= 2) {
                val query = q.trim()
                scope.launch {
                    results = withContext(Dispatchers.IO) {
                        val out = mutableListOf<Triple<Int, String, String>>()
                        book?.chapters?.forEachIndexed { i, c ->
                            val text = book.resource(c.href)?.let { org.jsoup.Jsoup.parse(String(it.first)).text() }.orEmpty()
                            var idx = text.indexOf(query, ignoreCase = true)
                            var n = 0
                            while (idx >= 0 && n < 20 && out.size < 200) {
                                val a = (idx - 50).coerceAtLeast(0); val b = (idx + query.length + 60).coerceAtMost(text.length)
                                out += Triple(i, c.title, "…" + text.substring(a, b) + "…")
                                idx = text.indexOf(query, idx + query.length, ignoreCase = true); n++
                            }
                        }
                        out
                    }
                }
            }
        }
        val r = results
        if (r != null) {
            Text("${r.size} sonuç", color = InkSoft, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
            LazyColumn(Modifier.heightIn(max = 480.dp)) {
                items(r) { (ch, title, snip) ->
                    Column(Modifier.fillMaxWidth().clickable { onGo(ch, q.trim()) }.padding(vertical = 8.dp)) {
                        Text(title, color = LocalTint.current.accent, fontSize = 12.sp)
                        Text(snip, color = Ink, fontSize = 14.sp, maxLines = 3)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Hızlı okuma (RSVP): kelimeler ekranın ortasında tek tek
// ---------------------------------------------------------------------------------------------

@Composable
fun RsvpOverlay(book: HtmlBook?, chapter: Int, wpm: Int, onWpm: (Int) -> Unit, onDismiss: () -> Unit) {
    val words by produceState<List<String>>(emptyList(), book, chapter) {
        value = withContext(Dispatchers.IO) {
            book?.chapters?.getOrNull(chapter)?.let { c -> book.resource(c.href) }?.let { Paragraphs.of(String(it.first)) }
                .orEmpty().joinToString(" ").split(Regex("\\s+")).filter { it.isNotBlank() }
        }
    }
    var i by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var speed by remember { mutableIntStateOf(wpm) }
    LaunchedEffect(playing, speed, words) {
        while (playing && i < words.size) {
            val w = words[i]
            // Noktalama ve uzun kelimelerde kısa duraklama
            val extra = if (w.endsWith('.') || w.endsWith(',') || w.endsWith(';') || w.endsWith('?') || w.endsWith('!')) 1.8 else if (w.length > 9) 1.3 else 1.0
            delay((60_000.0 / speed * extra).toLong())
            i++
        }
        if (i >= words.size) playing = false
    }
    Box(Modifier.fillMaxSize().background(Color(0xF00E0C10)).clickable { playing = !playing }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            val w = words.getOrNull(i).orEmpty()
            val orp = when { w.length <= 1 -> 0; w.length <= 5 -> 1; w.length <= 9 -> 2; else -> 3 }
            Text(
                buildAnnotatedString {
                    w.forEachIndexed { k, ch ->
                        if (k == orp) withStyle(SpanStyle(color = LocalTint.current.accent, fontWeight = FontWeight.Bold)) { append(ch) } else append(ch)
                    }
                },
                color = Ink, fontSize = 40.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(30.dp))
            Text(if (playing) "Dokun: duraklat" else if (i >= words.size && words.isNotEmpty()) "Bölüm bitti" else "Dokun: başlat", color = InkSoft, fontSize = 13.sp)
            Text("${i}/${words.size} kelime · $speed kelime/dk", color = InkFaint, fontSize = 12.sp)
            Slider(speed.toFloat(), { speed = it.toInt(); onWpm(speed) }, valueRange = 150f..800f, modifier = Modifier.padding(top = 16.dp),
                colors = SliderDefaults.colors(thumbColor = LocalTint.current.accent, activeTrackColor = LocalTint.current.accent))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("− 10 kelime") { i = (i - 10).coerceAtLeast(0) }
                GhostButton("Kapat") { playing = false; onDismiss() }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Seçim çevirisi, not, vurgu düzenleme, kitap bitti
// ---------------------------------------------------------------------------------------------

@Composable
fun SelectionSheet(text: String, translation: String?, onCard: () -> Unit, onHighlight: () -> Unit, onDismiss: () -> Unit) {
    Sheet(onDismiss) {
        Text(text, color = InkSoft, fontSize = 14.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Text(translation ?: "Çevriliyor…", color = Ink, fontSize = 18.sp)
        Translate.detected?.let { Text("${it.uppercase()} → TR · Google Çeviri", color = InkFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)) }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button("Gelisio'ya kart", Modifier.weight(1f), onClick = onCard)
            GhostButton("Vurgula", Modifier.weight(1f), onClick = onHighlight)
        }
    }
}

@Composable
fun NoteDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var t by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF17141A),
        title = { Text("Not", color = Ink) },
        text = { OutlinedTextField(t, { t = it }, minLines = 3, colors = fieldColors(), modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton({ onSave(t.trim()) }) { Text("Kaydet", color = LocalTint.current.accent) } },
        dismissButton = { TextButton(onDismiss) { Text("Vazgeç", color = InkSoft) } },
    )
}

@Composable
fun HighlightSheet(h: Highlight, onDismiss: () -> Unit, onChange: (Highlight) -> Unit, onDelete: () -> Unit, onCard: () -> Unit) {
    var note by remember(h.id) { mutableStateOf(h.note) }
    var tags by remember(h.id) { mutableStateOf(h.tags) }
    var tr by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Sheet(onDismiss) {
        Text(h.text, color = Ink, fontSize = 15.sp, maxLines = 8, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HL_COLORS.forEach { (k, c) ->
                Box(Modifier.size(34.dp).clip(CircleShape).background(c.copy(alpha = if (h.color == k) 1f else 0.45f)).clickable { onChange(h.copy(color = k)) })
            }
        }
        OutlinedTextField(note, { note = it }, label = { Text("Not") }, colors = fieldColors(), modifier = Modifier.fillMaxWidth(), minLines = 2)
        OutlinedTextField(tags, { tags = it }, label = { Text("Etiketler (virgülle)") }, singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        tr?.let { Text(it, color = LocalTint.current.accent, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp)) }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button("Kaydet", Modifier.weight(1f)) { onChange(h.copy(note = note.trim(), tags = tags.trim())); onDismiss() }
            GhostButton("Çevir", Modifier.weight(0.8f)) { scope.launch { tr = runCatching { Translate.one(h.text) }.getOrElse { "Çevrilemedi" } } }
            GhostButton("Kart", Modifier.weight(0.6f), onClick = onCard)
            GhostButton("Sil", Modifier.weight(0.6f), onClick = onDelete)
        }
    }
}

@Composable
fun FinishSheet(b: Book, onDismiss: () -> Unit, onSave: (Int, String) -> Unit) {
    var rating by remember { mutableIntStateOf(b.rating) }
    var review by remember { mutableStateOf(b.review) }
    Sheet(onDismiss) {
        Text("Kitabın sonuna geldin", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("“Bitti” rafına taşıyayım mı?", color = InkSoft, fontSize = 14.sp)
        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..5).forEach { r -> Text(if (r <= rating) "★" else "☆", color = LocalTint.current.accent, fontSize = 30.sp, modifier = Modifier.clickable { rating = r }) }
        }
        OutlinedTextField(review, { review = it }, label = { Text("Kısa not (isteğe bağlı)") }, colors = fieldColors(), modifier = Modifier.fillMaxWidth(), minLines = 2)
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button("Bitti olarak kaydet", Modifier.weight(1f)) { onSave(rating, review.trim()) }
            GhostButton("Sonra", Modifier.weight(0.5f), onClick = onDismiss)
        }
    }
}

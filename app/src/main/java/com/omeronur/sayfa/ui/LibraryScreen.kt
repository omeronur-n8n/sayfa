package com.omeronur.sayfa.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omeronur.sayfa.data.Book
import com.omeronur.sayfa.data.Cloud
import com.omeronur.sayfa.data.Library
import com.omeronur.sayfa.data.SayfaDb
import kotlinx.coroutines.launch
import java.io.File

private val SHELVES = listOf("all" to "Tümü", "okunuyor" to "Okunuyor", "okunacak" to "Okunacak", "bitti" to "Bitti", "fav" to "★ Favoriler", "hidden" to "🔒 Gizli")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    onOpen: (Book) -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
    onUnlockHidden: (onOk: () -> Unit) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { SayfaDb.get(ctx) }
    val books by db.books().all().collectAsState(initial = null)
    var shelf by rememberSaveable { mutableStateOf("all") }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf("recent") }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<Book?>(null) }
    var hiddenOpen by rememberSaveable { mutableStateOf(false) }

    val all = books.orEmpty()
    val current = all.filter { !it.hidden && it.shelf == "okunuyor" }.maxByOrNull { it.openedAt }
    val list = all.filter { b ->
        when (shelf) {
            "hidden" -> b.hidden
            "fav" -> b.favorite && !b.hidden
            "all" -> !b.hidden
            else -> b.shelf == shelf && !b.hidden
        }
    }.filter { b ->
        query.isBlank() || listOf(b.title, b.author, b.tags, b.series).any { it.contains(query.trim(), ignoreCase = true) }
    }.filter { b -> group == null || b.author == group || b.series == group }
        .let { l ->
            when (sort) {
                "title" -> l.sortedBy { it.title.lowercase() }
                "author" -> l.sortedBy { it.author.lowercase() }
                "progress" -> l.sortedByDescending { it.progress }
                else -> l
            }
        }
    // Aynı dosyanın kopyaları (başlık + yazar aynı)
    val dupes = all.groupBy { (it.title.lowercase().trim() to it.author.lowercase().trim()) }.filter { it.value.size > 1 }.size

    SayfaTheme(Tint.of(current?.color ?: 0xFF6E5A8A.toInt())) {
        GradientBackground {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(108.dp),
                modifier = Modifier.fillMaxSize().statusBarsPadding(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 100.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                        Logo(38.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Sayfa", color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Black)
                        Spacer(Modifier.weight(1f))
                        RoundIcon(Icons.Filled.Search, "Ara") { searching = !searching; if (!searching) query = "" }
                        Spacer(Modifier.width(8.dp))
                        RoundIcon(Icons.Filled.Settings, "Ayarlar", onClick = onSettings)
                    }
                }
                if (searching) item(span = { GridItemSpan(maxLineSpan) }) {
                    OutlinedTextField(query, { query = it }, placeholder = { Text("Başlık, yazar, etiket, seri") }, singleLine = true,
                        colors = fieldColors(), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
                }
                if (current != null && shelf == "all" && query.isBlank()) item(span = { GridItemSpan(maxLineSpan) }) {
                    ContinueCard(current) { onOpen(current) }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SHELVES.forEach { (k, l) ->
                                val n = when (k) { "all" -> all.count { !it.hidden }; "fav" -> all.count { it.favorite && !it.hidden }; "hidden" -> -1; else -> all.count { it.shelf == k && !it.hidden } }
                                Pill(if (n >= 0) "$l $n" else l, shelf == k) {
                                    if (k == "hidden" && !hiddenOpen) onUnlockHidden { hiddenOpen = true; shelf = "hidden" } else shelf = k
                                }
                            }
                        }
                        Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf("recent" to "Son açılan", "title" to "Ada göre", "author" to "Yazara göre", "progress" to "İlerlemeye göre").forEach { (k, l) ->
                                Text(l, color = if (sort == k) LocalTint.current.accent else InkFaint, fontSize = 12.sp,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).combinedClickable(onClick = { sort = k }).padding(6.dp))
                            }
                            group?.let { g -> Pill("✕ $g", true) { group = null } }
                        }
                        if (dupes > 0 && shelf == "all") Text("$dupes kitabın birden fazla kopyası var", color = InkFaint, fontSize = 12.sp)
                    }
                }
                when {
                    books == null -> Unit
                    all.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Card(Modifier.padding(top = 20.dp)) {
                            Text("Kitaplığın boş", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("Telefondan, Google Drive'dan ya da ücretsiz kataloglardan kitap ekle. EPUB, PDF, FB2, DOCX, TXT, MD, HTML ve CBZ açılır.",
                                color = InkSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
                            Button("Kitap ekle", Modifier.fillMaxWidth(), onClick = onAdd)
                        }
                    }
                    list.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                        Text("Bu rafta kitap yok.", color = InkSoft, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(30.dp))
                    }
                    else -> items(list, key = { it.id }) { b ->
                        BookTile(b, onClick = { onOpen(b) }, onLong = { info = b })
                    }
                }
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
                Row(
                    Modifier.padding(20.dp).clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(listOf(LocalTint.current.accent, LocalTint.current.accent.copy(alpha = 0.8f))))
                        .combinedClickable(onClick = onAdd).padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Icon(Icons.Filled.Add, null, tint = Base)
                    Text(" Ekle", color = Base, fontWeight = FontWeight.Bold)
                }
            }
            info?.let { b ->
                BookInfoSheet(b, onDismiss = { info = null }, onChange = { nb -> scope.launch { db.books().update(nb); Cloud.pushBook(nb) } },
                    onDelete = {
                        scope.launch { db.highlights().deleteForBook(b.id); db.books().delete(b.id); Library.delete(ctx, b) }
                        info = null
                    },
                    onGroup = { g -> group = g; info = null })
            }
        }
    }
}

@Composable
fun Cover(b: Book, modifier: Modifier) {
    val bmp = remember(b.coverPath) { b.coverPath?.let { p -> runCatching { BitmapFactory.decodeFile(p)?.asImageBitmap() }.getOrNull() } }
    val t = Tint.of(b.color)
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(t.accent, t.top))), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp, b.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(b.title, color = Base, fontWeight = FontWeight.Bold, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis)
            if (b.author.isNotBlank()) Text(b.author, color = Base.copy(alpha = 0.75f), fontSize = 10.sp, textAlign = TextAlign.Center, maxLines = 2)
        }
        Text(b.format.uppercase(), color = Ink, fontSize = 9.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 4.dp, vertical = 1.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookTile(b: Book, onClick: () -> Unit, onLong: () -> Unit) {
    Column(Modifier.combinedClickable(onClick = onClick, onLongClick = onLong)) {
        Cover(b, Modifier.fillMaxWidth().aspectRatio(0.68f))
        if (b.progress > 0f && b.shelf != "bitti") {
            LinearProgressIndicator(progress = { b.progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp).clip(RoundedCornerShape(2.dp)),
                color = Tint.of(b.color).accent, trackColor = Color.White.copy(alpha = 0.1f))
        }
        Text(b.title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(
            listOfNotNull(b.author.ifBlank { null }, if (b.shelf == "bitti") "✓" else null, if (b.rating > 0) "★".repeat(b.rating) else null).joinToString(" · "),
            color = InkFaint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueCard(b: Book, onClick: () -> Unit) {
    val t = Tint.of(b.color)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(Brush.horizontalGradient(listOf(t.accent.copy(alpha = 0.35f), t.top.copy(alpha = 0.5f))))
            .combinedClickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(b, Modifier.width(64.dp).aspectRatio(0.68f))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text("KALDIĞIN YERDEN", color = InkSoft, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(b.title, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (b.author.isNotBlank()) Text(b.author, color = InkSoft, fontSize = 13.sp, maxLines = 1)
            LinearProgressIndicator(progress = { b.progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = t.accent, trackColor = Color.White.copy(alpha = 0.12f))
            Text("%${(b.progress * 100).toInt()}", color = InkSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookInfoSheet(b: Book, onDismiss: () -> Unit, onChange: (Book) -> Unit, onDelete: () -> Unit, onGroup: (String) -> Unit) {
    var title by remember(b.id) { mutableStateOf(b.title) }
    var author by remember(b.id) { mutableStateOf(b.author) }
    var tags by remember(b.id) { mutableStateOf(b.tags) }
    var series by remember(b.id) { mutableStateOf(b.series) }
    var confirm by remember { mutableStateOf(false) }
    Sheet(onDismiss) {
        Row {
            Cover(b, Modifier.width(80.dp).aspectRatio(0.68f))
            Column(Modifier.padding(start = 14.dp)) {
                Text(b.title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 3)
                Text("${b.format.uppercase()} · ${b.size / 1024} KB · %${(b.progress * 100).toInt()}", color = InkSoft, fontSize = 12.sp)
                if (b.source.startsWith("drive")) Text("Google Drive'dan", color = InkFaint, fontSize = 12.sp)
                Row(Modifier.padding(top = 6.dp)) {
                    (1..5).forEach { r -> Text(if (r <= b.rating) "★" else "☆", color = LocalTint.current.accent, fontSize = 22.sp,
                        modifier = Modifier.combinedClickable(onClick = { onChange(b.copy(rating = if (b.rating == r) 0 else r)) })) }
                }
            }
        }
        Row(Modifier.padding(vertical = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("okunuyor" to "Okunuyor", "okunacak" to "Okunacak", "bitti" to "Bitti").forEach { (k, l) -> Pill(l, b.shelf == k) { onChange(b.copy(shelf = k, finishedAt = if (k == "bitti") System.currentTimeMillis() else b.finishedAt)) } }
            Pill(if (b.favorite) "★ Favori" else "☆ Favori", b.favorite) { onChange(b.copy(favorite = !b.favorite)) }
            Pill(if (b.hidden) "🔒 Gizli" else "Gizle", b.hidden) { onChange(b.copy(hidden = !b.hidden)) }
        }
        OutlinedTextField(title, { title = it }, label = { Text("Başlık") }, singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(author, { author = it }, label = { Text("Yazar") }, singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        OutlinedTextField(series, { series = it }, label = { Text("Seri") }, singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        OutlinedTextField(tags, { tags = it }, label = { Text("Etiketler (virgülle)") }, singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button("Kaydet", Modifier.weight(1f)) { onChange(b.copy(title = title.trim().ifBlank { b.title }, author = author.trim(), series = series.trim(), tags = tags.trim())); onDismiss() }
            if (b.author.isNotBlank()) GhostButton("Yazarın kitapları", Modifier.weight(1f)) { onGroup(b.author) }
        }
        if (b.series.isNotBlank()) GhostButton("Serinin kitapları", Modifier.fillMaxWidth().padding(top = 8.dp)) { onGroup(b.series) }
        GhostButton(if (confirm) "Emin misin? Dokun: sil" else "Kitabı sil", Modifier.fillMaxWidth().padding(top = 8.dp)) { if (confirm) onDelete() else confirm = true }
    }
}

@Suppress("unused")
private fun exists(b: Book) = File(b.path).exists()

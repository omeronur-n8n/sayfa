package com.omeronur.sayfa.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.google.android.gms.auth.api.identity.Identity
import com.omeronur.sayfa.data.Auth
import com.omeronur.sayfa.data.Book
import com.omeronur.sayfa.data.Cloud
import com.omeronur.sayfa.data.Drive
import com.omeronur.sayfa.data.Highlight
import com.omeronur.sayfa.data.Library
import com.omeronur.sayfa.data.Opds
import com.omeronur.sayfa.data.Prefs
import com.omeronur.sayfa.data.SayfaDb
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

// ---------------------------------------------------------------------------------------------
// Ortak üst çubuk
// ---------------------------------------------------------------------------------------------

@Composable
fun TopBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", onClick = onBack)
        Text(title, color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 12.dp))
        trailing()
    }
}

// ---------------------------------------------------------------------------------------------
// Giriş seçimi
// ---------------------------------------------------------------------------------------------

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    SayfaTheme {
        GradientBackground {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Logo(110.dp)
                Text("Sayfa", color = Ink, fontSize = 40.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 12.dp))
                Text("Kitapların, notların ve kaldığın yer — göz yormadan.", color = InkSoft, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 40.dp))
                Card(Modifier.fillMaxWidth()) {
                    Text("Google ile giriş", color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("İlerleme, raflar, vurgu ve notlar cihazlar arasında eşitlenir. Uygulamayı silip yükleyince geri gelir.", color = InkSoft, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                    Button(if (busy) "Bağlanıyor…" else "Google ile devam et", Modifier.fillMaxWidth(), enabled = !busy && Auth.available(ctx)) {
                        busy = true; err = null
                        scope.launch {
                            runCatching { Auth.signIn(ctx as Activity) }
                                .onSuccess { Prefs.setMode(ctx, "google"); runCatching { Cloud.sync() }; onDone() }
                                .onFailure { err = it.message ?: "Giriş başarısız"; busy = false }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Card(Modifier.fillMaxWidth()) {
                    Text("Yalnızca bu cihaz", color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Hesap yok, internet gerekmez. Her şey telefonda kalır. İstediğin zaman ayarlardan Google'a geçebilirsin.", color = InkSoft, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                    GhostButton("Yerel olarak kullan", Modifier.fillMaxWidth()) { Prefs.setMode(ctx, "local"); onDone() }
                }
                err?.let { Text(it, color = Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Kitap ekleme: cihaz · Drive · ücretsiz katalog · izlenen klasör
// ---------------------------------------------------------------------------------------------

@Composable
fun AddSheet(onDismiss: () -> Unit, onDrive: () -> Unit, onCatalog: () -> Unit, onImported: (Book?) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            var last: Book? = null
            uris.forEachIndexed { i, u ->
                status = "Ekleniyor ${i + 1}/${uris.size}…"
                runCatching { Library.import(ctx, u) }.onSuccess { last = it }.onFailure { status = "Açılamadı: ${it.message}" }
            }
            onImported(if (uris.size == 1) last else null)
        }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        Prefs.setWatchFolder(ctx, uri.toString())
        scope.launch { status = "Klasör taranıyor…"; val n = WatchFolder.scan(ctx); status = "$n yeni kitap eklendi" }
    }
    Sheet(onDismiss) {
        Text("Kitap ekle", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        AddRow("Telefondan seç", "EPUB, PDF, FB2, DOCX, TXT, MD, HTML, CBZ · birden fazla seçebilirsin") { pick.launch(arrayOf("*/*")) }
        AddRow("Google Drive", "Drive'daki kitaplarını listele ve indir") { onDrive() }
        AddRow("Ücretsiz kitaplar", "Project Gutenberg ve OPDS katalogları") { onCatalog() }
        AddRow(if (Prefs.watchFolder(ctx) == null) "Klasör izle" else "İzlenen klasörü değiştir", "Klasöre koyduğun yeni kitaplar otomatik eklenir") { folder.launch(null) }
        status?.let { Text(it, color = LocalTint.current.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
    }
}

@Composable
private fun AddRow(title: String, sub: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 6.dp)) {
        Text(title, color = Ink, fontWeight = FontWeight.SemiBold)
        Text(sub, color = InkSoft, fontSize = 12.sp)
    }
}

/** İzlenen klasördeki yeni kitapları içe aktarır. */
object WatchFolder {
    private val EXT = setOf("epub", "pdf", "fb2", "txt", "md", "markdown", "html", "htm", "docx", "cbz")
    suspend fun scan(ctx: Context): Int {
        val tree = Prefs.watchFolder(ctx)?.let(Uri::parse) ?: return 0
        val root = androidx.documentfile.provider.DocumentFile.fromTreeUri(ctx, tree) ?: return 0
        val seen = Prefs.seenInFolder(ctx).toMutableSet()
        var n = 0
        fun walk(d: androidx.documentfile.provider.DocumentFile, depth: Int, out: MutableList<androidx.documentfile.provider.DocumentFile>) {
            d.listFiles().forEach { f ->
                if (f.isDirectory && depth < 3) walk(f, depth + 1, out)
                else if (f.isFile && f.name?.substringAfterLast('.')?.lowercase() in EXT) out += f
            }
        }
        val files = mutableListOf<androidx.documentfile.provider.DocumentFile>()
        runCatching { walk(root, 0, files) }
        files.filter { it.uri.toString() !in seen }.forEach { f ->
            if (runCatching { Library.import(ctx, f.uri, "folder", f.name) }.isSuccess) n++
            seen += f.uri.toString()
        }
        Prefs.setSeenInFolder(ctx, seen)
        return n
    }
}

// ---------------------------------------------------------------------------------------------
// Google Drive
// ---------------------------------------------------------------------------------------------

@Composable
fun DriveScreen(onBack: () -> Unit, onOpen: (Book) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf<String?>(null) }
    var files by remember { mutableStateOf<List<Drive.File>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }

    fun load() {
        val t = token ?: return
        scope.launch { err = null; files = null; runCatching { Drive.list(t, q.trim()) }.onSuccess { files = it }.onFailure { err = it.message } }
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        runCatching { Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(r.data).accessToken }
            .onSuccess { token = it; load() }.onFailure { err = "Drive izni verilmedi" }
    }
    LaunchedEffect(Unit) {
        runCatching { Drive.authorize(ctx as Activity) }.onSuccess { res ->
            if (res.hasResolution()) res.pendingIntent?.let { consent.launch(IntentSenderRequest.Builder(it.intentSender).build()) }
            else { token = res.accessToken; load() }
        }.onFailure { err = "Drive'a bağlanılamadı: ${it.message}" }
    }

    SayfaTheme {
        GradientBackground {
            Column(Modifier.fillMaxSize()) {
                TopBar("Google Drive", onBack)
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(q, { q = it }, placeholder = { Text("Drive'da ara") }, singleLine = true, colors = fieldColors(), shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Button("Ara", enabled = token != null) { load() }
                }
                err?.let { Text(it, color = Danger, modifier = Modifier.padding(16.dp)) }
                busy?.let { Text(it, color = LocalTint.current.accent, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
                val f = files
                when {
                    f == null && err == null -> Text("Yükleniyor…", color = InkSoft, modifier = Modifier.padding(16.dp))
                    f != null && f.isEmpty() -> Text("Drive'da kitap bulunamadı.", color = InkSoft, modifier = Modifier.padding(16.dp))
                    f != null -> LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                        items(f, key = { it.id }) { file ->
                            Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = {
                                if (busy != null) return@Card
                                busy = "İndiriliyor: ${file.name}"
                                scope.launch {
                                    runCatching { Drive.download(ctx, token!!, file) }
                                        .onSuccess { busy = null; onOpen(it) }
                                        .onFailure { busy = null; err = it.message }
                                }
                            }) {
                                Text(file.name, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("${file.size / 1024} KB · ${file.modified.take(10)}", color = InkFaint, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Ücretsiz katalog (OPDS)
// ---------------------------------------------------------------------------------------------

@Composable
fun CatalogScreen(onBack: () -> Unit, onOpen: (Book) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val feeds = remember { listOf("Gutenberg" to Opds.GUTENBERG) + Prefs.opdsFeeds(ctx).map { it.substringAfter("://").substringBefore('/') to it } }
    var feed by remember { mutableStateOf(feeds.first().second) }
    var q by remember { mutableStateOf("") }
    var res by remember { mutableStateOf<List<Opds.Entry>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var addFeed by remember { mutableStateOf(false) }
    SayfaTheme {
        GradientBackground {
            Column(Modifier.fillMaxSize()) {
                TopBar("Ücretsiz kitaplar", onBack) { RoundText("+") { addFeed = true } }
                Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    feeds.forEach { (n, u) -> Pill(n, feed == u) { feed = u } }
                }
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(q, { q = it }, placeholder = { Text("Kitap ya da yazar") }, singleLine = true, colors = fieldColors(), shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Button("Ara", enabled = q.isNotBlank() || !feed.endsWith("=")) {
                        scope.launch { err = null; res = null; runCatching { Opds.search(feed, q.trim()) }.onSuccess { res = it }.onFailure { err = it.message } }
                    }
                }
                err?.let { Text(it, color = Danger, modifier = Modifier.padding(horizontal = 16.dp)) }
                busy?.let { Text(it, color = LocalTint.current.accent, modifier = Modifier.padding(horizontal = 16.dp)) }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                    items(res.orEmpty()) { e ->
                        Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = {
                            if (e.epub == null || busy != null) return@Card
                            busy = "İndiriliyor: ${e.title}"
                            scope.launch { runCatching { Opds.download(ctx, e) }.onSuccess { busy = null; onOpen(it) }.onFailure { busy = null; err = it.message } }
                        }) {
                            Text(e.title, color = Ink, fontWeight = FontWeight.SemiBold)
                            if (e.author.isNotBlank()) Text(e.author, color = InkSoft, fontSize = 13.sp)
                            if (e.summary.isNotBlank()) Text(e.summary, color = InkFaint, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (e.epub == null) Text("EPUB yok", color = Danger, fontSize = 11.sp)
                        }
                    }
                }
            }
            if (addFeed) {
                var url by remember { mutableStateOf("https://") }
                Sheet({ addFeed = false }) {
                    Text("OPDS kataloğu ekle", color = Ink, fontWeight = FontWeight.Bold)
                    Text("Arama için adres sonu \"=\" ile bitmeli (ör. …search?q=).", color = InkSoft, fontSize = 12.sp)
                    OutlinedTextField(url, { url = it }, singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    Button("Ekle", Modifier.fillMaxWidth()) { Prefs.setOpdsFeeds(ctx, Prefs.opdsFeeds(ctx) + url.trim()); addFeed = false }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Tüm vurgular: arama, etiket, Markdown dışa aktarma, alıntı kartı
// ---------------------------------------------------------------------------------------------

@Composable
fun HighlightsScreen(onBack: () -> Unit, onOpenBook: (Book, Int) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { SayfaDb.get(ctx) }
    val all by db.highlights().all().collectAsState(initial = emptyList())
    val books by db.books().all().collectAsState(initial = emptyList())
    val byId = books.associateBy { it.id }
    var q by remember { mutableStateOf("") }
    var edit by remember { mutableStateOf<Highlight?>(null) }
    val list = all.filter { h -> q.isBlank() || listOf(h.text, h.note, h.tags, byId[h.bookId]?.title.orEmpty()).any { it.contains(q, true) } }
    SayfaTheme {
        GradientBackground {
            Column(Modifier.fillMaxSize()) {
                TopBar("Vurgular ve notlar", onBack) {
                    RoundText("⇪") { shareText(ctx, "Sayfa vurguları", Export.markdown(list, byId)) }
                }
                OutlinedTextField(q, { q = it }, placeholder = { Text("Metin, not, etiket ya da kitap") }, singleLine = true, colors = fieldColors(),
                    shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                Text("${list.size} vurgu", color = InkFaint, fontSize = 12.sp, modifier = Modifier.padding(16.dp, 8.dp))
                LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 0.dp, 16.dp, 40.dp)) {
                    items(list, key = { it.id }) { h ->
                        val b = byId[h.bookId]
                        Card(Modifier.fillMaxWidth().padding(bottom = 10.dp), onClick = { edit = h }) {
                            Row {
                                Box(Modifier.width(4.dp).height(40.dp).background(HL_COLORS.firstOrNull { it.first == h.color }?.second ?: Color.Yellow, RoundedCornerShape(2.dp)))
                                Column(Modifier.padding(start = 10.dp)) {
                                    Text(h.text, color = Ink, fontSize = 15.sp)
                                    if (h.note.isNotBlank()) Text("✎ ${h.note}", color = InkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                                    Text(listOfNotNull(b?.title, h.tags.ifBlank { null }?.let { "#" + it.replace(",", " #") }).joinToString(" · "),
                                        color = InkFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp).clickable { b?.let { onOpenBook(it, h.chapter) } })
                                }
                            }
                        }
                    }
                }
            }
            edit?.let { h ->
                HighlightSheet(h, onDismiss = { edit = null },
                    onChange = { nh -> scope.launch { db.highlights().upsert(nh); byId[nh.bookId]?.let { Cloud.pushHighlight(nh, it.key) } }; edit = nh },
                    onDelete = { scope.launch { db.highlights().delete(h.id); Cloud.deleteHighlight(h.id) }; edit = null },
                    onCard = { byId[h.bookId]?.let { QuoteCard.share(ctx, h.text, it) } })
            }
        }
    }
}

object Export {
    fun markdown(list: List<Highlight>, books: Map<String, Book>): String = buildString {
        list.groupBy { it.bookId }.forEach { (id, hs) ->
            val b = books[id]
            append("# ").append(b?.title ?: "Kitap").append('\n')
            if (!b?.author.isNullOrBlank()) append("*").append(b!!.author).append("*\n")
            append('\n')
            hs.sortedWith(compareBy({ it.chapter }, { it.createdAt })).forEach { h ->
                append("> ").append(h.text.replace("\n", "\n> ")).append('\n')
                if (h.note.isNotBlank()) append("\n").append(h.note).append('\n')
                if (h.tags.isNotBlank()) append(h.tags.split(',').joinToString(" ") { "#" + it.trim().replace(' ', '-') }).append('\n')
                append('\n')
            }
        }
    }
}

fun shareText(ctx: Context, subject: String, text: String) {
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text), subject))
}

/** Alıntıyı kitabın renginde bir görsel karta çizip paylaşır. */
object QuoteCard {
    fun render(text: String, b: Book): Bitmap {
        val w = 1080; val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val t = Tint.of(b.color)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w * 0.4f, h.toFloat(), t.top.toArgb(), t.bottom.toArgb(), Shader.TileMode.CLAMP) })
        val quote = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Ink.toArgb(); textSize = if (text.length > 280) 44f else 56f; typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL) }
        val body = "“" + text.trim().take(600) + "”"
        val layout = StaticLayout.Builder.obtain(body, 0, body.length, quote, w - 180).setLineSpacing(0f, 1.3f).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        c.save(); c.translate(90f, ((h - layout.height) / 2f - 60).coerceAtLeast(90f)); layout.draw(c); c.restore()
        val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = t.accent.toArgb(); textSize = 36f; typeface = Typeface.DEFAULT_BOLD }
        c.drawText(b.title.take(48), 90f, h - 170f, small)
        small.color = InkSoft.toArgb(); small.typeface = Typeface.DEFAULT
        if (b.author.isNotBlank()) c.drawText(b.author.take(48), 90f, h - 120f, small)
        small.textSize = 28f; small.color = InkFaint.toArgb()
        c.drawText("Sayfa", w - 170f, h - 120f, small)
        return bmp
    }

    fun share(ctx: Context, text: String, b: Book) {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "alinti.png")
        f.outputStream().use { render(text, b).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Alıntıyı paylaş"))
    }
}

// ---------------------------------------------------------------------------------------------
// İstatistik: günlük dakika, seri, yıllık hedef
// ---------------------------------------------------------------------------------------------

@Composable
fun StatsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val db = remember { SayfaDb.get(ctx) }
    val from = remember { LocalDate.now().minusDays(364).toString() }
    val sessions by db.sessions().since(from).collectAsState(initial = emptyList())
    val books by db.books().all().collectAsState(initial = emptyList())
    var daily by remember { mutableIntStateOf(Prefs.dailyGoal(ctx)) }
    var yearly by remember { mutableIntStateOf(Prefs.yearGoal(ctx)) }
    val perDay = sessions.groupBy { it.day }.mapValues { (_, l) -> l.sumOf { it.seconds } / 60 }
    val today = LocalDate.now()
    val streak = generateSequence(if ((perDay[today.toString()] ?: 0) > 0) today else today.minusDays(1)) { it.minusDays(1) }
        .takeWhile { (perDay[it.toString()] ?: 0) > 0 }.count()
    val finishedThisYear = books.count { it.finishedAt > 0 && java.time.Instant.ofEpochMilli(it.finishedAt).atZone(java.time.ZoneId.systemDefault()).year == today.year }
    val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val todayMin = perDay[today.toString()] ?: 0
    val totalH = sessions.sumOf { it.seconds } / 3600
    SayfaTheme {
        GradientBackground {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                TopBar("Okuma istatistiği", onBack)
                Column(Modifier.padding(16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatBox("Bugün", "$todayMin/$daily dk", Modifier.weight(1f))
                        StatBox("Seri", "$streak gün", Modifier.weight(1f))
                        StatBox("Bu yıl", "$finishedThisYear/$yearly", Modifier.weight(1f))
                    }
                    Card(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                        Text("Son 7 gün", color = InkSoft, fontSize = 13.sp)
                        val max = (week.maxOf { perDay[it.toString()] ?: 0 }).coerceAtLeast(daily).coerceAtLeast(1)
                        Row(Modifier.fillMaxWidth().height(140.dp).padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                            week.forEach { d ->
                                val m = perDay[d.toString()] ?: 0
                                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
                                    Text(if (m > 0) "$m" else "", color = InkFaint, fontSize = 10.sp)
                                    Box(Modifier.width(18.dp).height((100f * m / max).dp.coerceAtLeast(3.dp)).clip(RoundedCornerShape(6.dp))
                                        .background(if (m >= daily) LocalTint.current.accent else LocalTint.current.accent.copy(alpha = 0.4f)))
                                    Text(listOf("Pt", "Sa", "Ça", "Pe", "Cu", "Ct", "Pz")[d.dayOfWeek.value - 1], color = InkSoft, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    Card(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                        Text("Son 12 hafta", color = InkSoft, fontSize = 13.sp)
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            val start = today.minusDays(83L + (today.dayOfWeek.value - 1))
                            (0 until 12).forEach { wk ->
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    (0 until 7).forEach { dd ->
                                        val d = start.plusDays((wk * 7 + dd).toLong())
                                        val m = perDay[d.toString()] ?: 0
                                        val a = when { d.isAfter(today) -> 0f; m == 0 -> 0.08f; m < daily / 2 -> 0.35f; m < daily -> 0.6f; else -> 1f }
                                        Box(Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)).background(LocalTint.current.accent.copy(alpha = a)))
                                    }
                                }
                            }
                        }
                        Text("Toplam $totalH saat · ${books.count { it.shelf == "bitti" }} kitap bitti", color = InkFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                    }
                    Card(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                        SliderRow("Günlük hedef", daily.toFloat(), 5f..120f, "$daily dk") { daily = it.toInt(); Prefs.setDailyGoal(ctx, daily) }
                        SliderRow("Yıllık kitap hedefi", yearly.toFloat(), 1f..100f, "$yearly kitap") { yearly = it.toInt(); Prefs.setYearGoal(ctx, yearly) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier) {
    Card(modifier) {
        Text(label, color = InkSoft, fontSize = 12.sp)
        Text(value, color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------
// Uygulama ayarları
// ---------------------------------------------------------------------------------------------

@Composable
fun AppSettingsScreen(onBack: () -> Unit, onStats: () -> Unit, onHighlights: () -> Unit, onSignedOut: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var lock by remember { mutableStateOf(Prefs.appLock(ctx)) }
    var syncing by remember { mutableStateOf<String?>(null) }
    val mode = Prefs.mode(ctx)
    val user = Auth.user(ctx)
    SayfaTheme {
        GradientBackground {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                TopBar("Ayarlar", onBack)
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Card(Modifier.fillMaxWidth()) {
                        Text("Hesap", color = InkSoft, fontSize = 12.sp)
                        if (mode == "google" && user != null) {
                            Text(user.email ?: user.displayName ?: "Google hesabı", color = Ink, fontWeight = FontWeight.SemiBold)
                            Text("İlerleme, raflar, vurgular eşitleniyor", color = InkFaint, fontSize = 12.sp)
                            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(syncing ?: "Şimdi eşitle", Modifier.weight(1f)) {
                                    syncing = "Eşitleniyor…"
                                    scope.launch { syncing = runCatching { Cloud.sync() }.fold({ "Eşitlendi" }, { "Hata: ${it.message}" }) }
                                }
                                GhostButton("Çıkış yap", Modifier.weight(1f)) { scope.launch { Auth.signOut(ctx); Prefs.setMode(ctx, "local"); onSignedOut() } }
                            }
                        } else {
                            Text("Yalnızca bu cihaz", color = Ink, fontWeight = FontWeight.SemiBold)
                            Button("Google ile giriş yap", Modifier.fillMaxWidth().padding(top = 10.dp), enabled = Auth.available(ctx)) {
                                scope.launch {
                                    runCatching { Auth.signIn(ctx as Activity) }.onSuccess { Prefs.setMode(ctx, "google"); syncing = "Eşitleniyor…"; runCatching { Cloud.sync() }; syncing = "Eşitlendi" }
                                        .onFailure { syncing = it.message }
                                }
                            }
                            syncing?.let { Text(it, color = InkSoft, fontSize = 12.sp) }
                        }
                    }
                    Card(Modifier.fillMaxWidth()) {
                        ToggleRow("Uygulama kilidi (parmak izi / ekran kilidi)", lock) { lock = it; Prefs.setAppLock(ctx, it) }
                        Text("Gizli raf her durumda kilitle açılır.", color = InkFaint, fontSize = 12.sp)
                    }
                    Card(Modifier.fillMaxWidth(), onClick = onStats) { Text("Okuma istatistiği ve hedefler", color = Ink) }
                    Card(Modifier.fillMaxWidth(), onClick = onHighlights) { Text("Tüm vurgular · Markdown dışa aktar", color = Ink) }
                    Prefs.watchFolder(ctx)?.let { f ->
                        Card(Modifier.fillMaxWidth()) {
                            Text("İzlenen klasör", color = InkSoft, fontSize = 12.sp)
                            Text(Uri.decode(f).substringAfterLast(':'), color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            GhostButton("İzlemeyi bırak", Modifier.padding(top = 8.dp)) { Prefs.setWatchFolder(ctx, null) }
                        }
                    }
                    Text("Sayfa 1.0 · Çeviri: Google Çeviri · Katalog: Project Gutenberg", color = InkFaint, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

@Suppress("unused") private val unusedAspect = Modifier.aspectRatio(1f)

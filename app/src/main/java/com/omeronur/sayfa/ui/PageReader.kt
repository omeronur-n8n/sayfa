package com.omeronur.sayfa.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChanged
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.omeronur.sayfa.data.Cloud
import com.omeronur.sayfa.data.Prefs
import com.omeronur.sayfa.data.ReadSession
import com.omeronur.sayfa.data.SayfaDb
import com.omeronur.sayfa.data.Translate
import com.omeronur.sayfa.formats.Cbz
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/** PDF ya da CBZ sayfalarını bitmap olarak üretir (önbellekli, iş parçacığı güvenli). */
class PageSource(file: File, format: String) {
    private val lock = Mutex()
    private var pdf: PdfRenderer? = null
    private var fd: ParcelFileDescriptor? = null
    private var cbz: Cbz? = null
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    val count: Int
    /** Sayfa en-boy oranları (yerleşim için). */
    val ratios: List<Float>

    init {
        if (format == "pdf") {
            fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            pdf = PdfRenderer(fd!!)
            count = pdf!!.pageCount
            val first = pdf!!.openPage(0).use { it.height.toFloat() / it.width }
            ratios = List(count) { first }
        } else {
            cbz = Cbz(file)
            count = cbz!!.pages.size
            ratios = List(count) { 1.45f }
        }
    }

    @Volatile private var closed = false

    suspend fun page(i: Int, width: Int, crop: Boolean): Bitmap? = lock.withLock {
        if (closed) return null
        val key = "$i:$width:$crop"
        cache.get(key)?.let { return it }
        val bmp = withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
          runCatching {
            if (closed) return@runCatching null
            pdf?.let { r ->
                r.openPage(i).use { p ->
                    val h = (width * p.height.toFloat() / p.width).toInt()
                    Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(android.graphics.Color.WHITE)
                        p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            } ?: cbz?.page(i)?.let { bytes ->
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var sample = 1; while (o.outWidth / (sample * 2) >= width) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }
          }.getOrNull()
        } ?: return null
        val out = if (crop) cropMargins(bmp).also { if (it !== bmp) bmp.recycle() } else bmp
        cache.put(key, out)
        out
    }

    /** Beyaz kenar boşluklarını kırpar (kenarlardan içeri doğru tarama). */
    private fun cropMargins(b: Bitmap): Bitmap {
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        fun ink(x: Int, y: Int): Boolean { val c = px[y * w + x]; return ((c shr 16 and 255) + (c shr 8 and 255) + (c and 255)) < 690 }
        fun rowHas(y: Int) = (0 until w step 2).any { ink(it, y) }
        fun colHas(x: Int) = (0 until h step 2).any { ink(x, it) }
        var top = 0; while (top < h - 1 && !rowHas(top)) top++
        var bottom = h - 1; while (bottom > top && !rowHas(bottom)) bottom--
        var left = 0; while (left < w - 1 && !colHas(left)) left++
        var right = w - 1; while (right > left && !colHas(right)) right--
        val pad = (w * 0.02f).toInt()
        val l = (left - pad).coerceAtLeast(0); val t = (top - pad).coerceAtLeast(0)
        val r = (right + pad).coerceAtMost(w - 1); val bt = (bottom + pad).coerceAtMost(h - 1)
        if (r - l < w * 0.3f || bt - t < h * 0.3f) return b
        return Bitmap.createBitmap(b, l, t, r - l + 1, bt - t + 1)
    }

    /** Süren çizim bitince kapatır (çizim sırasında kapatmak çökmeye yol açıyordu). */
    fun close() {
        closed = true
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            lock.withLock { runCatching { pdf?.close() }; runCatching { fd?.close() }; runCatching { cbz?.close() } }
        }
    }
}

/** Gece modu renk filtreleri: loş (sıcak, karartılmış) ya da renk korumalı ters çevirme. */
private fun nightFilter(mode: String): ColorFilter? = when (mode) {
    "dim" -> ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        0.72f, 0f, 0f, 0f, 0f,
        0f, 0.66f, 0f, 0f, 0f,
        0f, 0f, 0.56f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )))
    "night" -> ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        // Ters çevir + tonu 180° döndür: metin açık, renkli görseller yaklaşık kendi tonunda kalır
        0.33f, -0.67f, -0.67f, 0f, 230f,
        -0.67f, 0.33f, -0.67f, 0f, 225f,
        -0.67f, -0.67f, 0.33f, 0f, 215f,
        0f, 0f, 0f, 1f, 0f,
    )))
    else -> null
}

@Composable
fun PageReaderScreen(bookId: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { SayfaDb.get(ctx) }
    val book by db.books().observe(bookId).collectAsState(initial = null)
    val b = book ?: return
    val src by produceState<PageSource?>(null, b.id) { value = withContext(Dispatchers.IO) { runCatching { PageSource(File(b.path), b.format) }.getOrNull() } }
    DisposableEffect(src) { onDispose { src?.close() } }

    var settings by remember { mutableStateOf(Prefs.reader(ctx)) }
    var night by remember { mutableStateOf(if (b.format == "cbz") "none" else "dim") }
    var crop by remember { mutableStateOf(b.format == "pdf") }
    var menu by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf(b.chapter) }
    var ocr by remember { mutableStateOf<String?>(null) }
    var ocrTr by remember { mutableStateOf<String?>(null) }
    val widthPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }.toInt()
    val renderW = (widthPx * 1.25f).toInt().coerceIn(720, 1600)

    fun save(p: Int) {
        val s = src ?: return
        current = p
        scope.launch {
            db.books().setPosition(b.id, p, 0f, if (s.count <= 1) 1f else p.toFloat() / (s.count - 1))
            db.books().get(b.id)?.let { Cloud.pushBook(it) }
        }
    }

    DisposableEffect(b.id) {
        val started = System.currentTimeMillis()
        onDispose {
            val sec = ((System.currentTimeMillis() - started) / 1000).toInt()
            if (sec >= 15) scope.launch(Dispatchers.IO) { db.sessions().insert(ReadSession(bookId = b.id, day = LocalDate.now().toString(), seconds = sec)) }
        }
    }

    BackHandler { if (ocr != null) ocr = null else onBack() }

    SayfaTheme(Tint.of(b.color)) {
        Box(Modifier.fillMaxSize().background(Color(0xFF121014))) {
            val s = src
            if (s == null) {
                Text("Açılıyor…", color = InkSoft, modifier = Modifier.align(Alignment.Center))
            } else {
                var scale by remember { mutableFloatStateOf(1f) }
                var offset by remember { mutableStateOf(Offset.Zero) }
                val zoom = Modifier
                    .pointerInput(Unit) {
                        // İki parmakla yakınlaştır; yakınken tek parmakla kaydır. Normal boyutta tek parmak sayfayı çevirir/kaydırır.
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val ev = awaitPointerEvent()
                                val pressed = ev.changes.count { it.pressed }
                                if (pressed >= 2 || scale > 1f) {
                                    val z = ev.calculateZoom(); val pan = ev.calculatePan()
                                    scale = (scale * z).coerceIn(1f, 5f)
                                    offset = if (scale == 1f) Offset.Zero else offset + pan
                                    ev.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (ev.changes.any { it.pressed })
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.2f },
                            onTap = { menu = !menu },
                        )
                    }
                    .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y)
                val filter = nightFilter(night)

                if (settings.paged) {
                    val pager = rememberPagerState(initialPage = b.chapter.coerceIn(0, (s.count - 1).coerceAtLeast(0))) { s.count }
                    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { save(it) } }
                    HorizontalPager(pager, Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().then(zoom), userScrollEnabled = scale == 1f) { i ->
                        PageImage(s, i, renderW, crop, filter, Modifier.fillMaxSize())
                    }
                    LaunchedEffect(current) { if (pager.currentPage != current) pager.scrollToPage(current) }
                } else {
                    val list = rememberLazyListState(initialFirstVisibleItemIndex = b.chapter.coerceIn(0, (s.count - 1).coerceAtLeast(0)))
                    LaunchedEffect(list) { snapshotFlow { list.firstVisibleItemIndex }.collect { save(it) } }
                    LazyColumn(Modifier.fillMaxSize().statusBarsPadding().then(zoom), state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(s.count) { i ->
                            PageImage(s, i, renderW, crop, filter, Modifier.fillMaxWidth().aspectRatio(1f / s.ratios[i].coerceIn(0.3f, 3f)))
                        }
                    }
                    LaunchedEffect(current) { if (list.firstVisibleItemIndex != current) list.scrollToItem(current) }
                }

                if (!menu) Text("${current + 1}/${s.count}", color = InkFaint.copy(alpha = 0.7f), fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(12.dp))

                AnimatedVisibility(menu, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
                    Row(
                        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)))
                            .statusBarsPadding().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", onClick = onBack)
                        Text(b.title, color = Ink, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    }
                }
                AnimatedVisibility(menu, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
                    Column(
                        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                            .navigationBarsPadding().padding(12.dp),
                    ) {
                        if (s.count > 1) Slider(
                            current.toFloat(), { current = it.toInt() }, valueRange = 0f..(s.count - 1).toFloat(),
                            onValueChangeFinished = { save(current) },
                            colors = SliderDefaults.colors(thumbColor = LocalTint.current.accent, activeTrackColor = LocalTint.current.accent),
                        )
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("Orijinal", night == "none") { night = "none" }
                            Pill("Loş", night == "dim") { night = "dim" }
                            Pill("Gece", night == "night") { night = "night" }
                            if (b.format == "pdf") Pill("Kenarları kırp", crop) { crop = !crop }
                            Pill(if (settings.paged) "Kaydırarak" else "Sayfa sayfa") {
                                settings = settings.copy(paged = !settings.paged); Prefs.setReader(ctx, settings)
                            }
                            Pill("Metni tanı (OCR)") {
                                ocr = "Metin tanınıyor…"; ocrTr = null
                                scope.launch {
                                    val bmp = s.page(current, renderW, false)
                                    ocr = if (bmp == null) "Sayfa okunamadı" else runCatching {
                                        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(bmp, 0)).await().text
                                    }.getOrElse { "Metin tanınamadı: ${it.message}" }.ifBlank { "Bu sayfada metin bulunamadı." }
                                }
                            }
                        }
                    }
                }

                ocr?.let { text ->
                    Sheet({ ocr = null }) {
                        Text("Sayfa ${current + 1} · tanınan metin", color = InkSoft, fontSize = 12.sp)
                        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                            SelectionContainer { Text(text, color = Ink, fontSize = 15.sp) }
                            ocrTr?.let { Spacer(Modifier.height(10.dp)); SelectionContainer { Text(it, color = LocalTint.current.accent, fontSize = 15.sp) } }
                        }
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button("Çevir", Modifier.weight(1f)) { scope.launch { ocrTr = runCatching { Translate.one(text) }.getOrElse { "Çevrilemedi" } } }
                            GhostButton("Kopyala", Modifier.weight(1f)) {
                                (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                                    .setPrimaryClip(android.content.ClipData.newPlainText("Sayfa", text))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageImage(s: PageSource, i: Int, width: Int, crop: Boolean, filter: ColorFilter?, modifier: Modifier) {
    val bmp by produceState<Bitmap?>(null, i, width, crop) { value = s.page(i, width, crop) }
    Box(modifier, contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), "Sayfa ${i + 1}", contentScale = ContentScale.Fit, colorFilter = filter, modifier = Modifier.fillMaxSize())
        else Text("${i + 1}", color = InkFaint)
    }
}

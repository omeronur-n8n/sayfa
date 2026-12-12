package com.omeronur.sayfa.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import com.omeronur.sayfa.MainActivity
import com.omeronur.sayfa.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.util.Locale

/** Okuyucu paragrafları: JS tarafıyla aynı seçim (en içteki blok öğeleri). */
object Paragraphs {
    const val SELECTOR = "p, h1, h2, h3, h4, h5, h6, li, blockquote, pre, dt, dd, figcaption"

    fun of(html: String): List<String> {
        val body = Jsoup.parse(html).body()
        return body.select(SELECTOR).filter { el -> el.select(SELECTOR).size == 1 } // kendisi dışında eşleşen torunu yok
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .let { l -> if (l.isEmpty()) listOf(body.text()).filter { it.isNotBlank() } else l }
    }

    @Suppress("unused")
    private fun leaf(e: Element) = e.select(SELECTOR).size == 1
}

/**
 * Sesli okuma: paragraf paragraf okur; bölüm bitince sıradakini ister ([onChapterEnd]).
 * Ekran kapalıyken de sürmesi için ön plan hizmetiyle (bildirim kontrolleri) birlikte çalışır.
 */
object ReadAloud {
    data class State(val playing: Boolean = false, val bookId: String? = null, val chapter: Int = -1, val index: Int = -1, val title: String = "")

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private var tts: TextToSpeech? = null
    private var ready = false
    private var queue: List<String> = emptyList()
    private var lang: String? = null
    private var rate = 1f
    private var pitch = 1f
    private var sleepAt = 0L
    private lateinit var app: Context
    var onChapterEnd: ((bookId: String, chapter: Int) -> Unit)? = null

    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
    }

    private fun ensure(then: () -> Unit) {
        if (tts != null && ready) return then()
        tts = TextToSpeech(app) { st ->
            ready = st == TextToSpeech.SUCCESS
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) {
                    id.toIntOrNull()?.let { _state.value = _state.value.copy(index = it) }
                }
                override fun onDone(id: String) {
                    val i = id.toIntOrNull() ?: return
                    if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) { stop(); return }
                    if (i >= queue.lastIndex) {
                        val s = _state.value
                        if (s.playing && s.bookId != null) onChapterEnd?.invoke(s.bookId, s.chapter)
                    }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String) {}
            })
            if (ready) then()
        }
    }

    /** [paragraphs] içinden [from] numaralı paragraftan başlayarak okur. */
    fun play(bookId: String, title: String, chapter: Int, paragraphs: List<String>, from: Int, language: String?, s: ReaderSettings) {
        queue = paragraphs; lang = language; rate = s.ttsRate; pitch = s.ttsPitch
        _state.value = State(true, bookId, chapter, from, title)
        ensure {
            val t = tts ?: return@ensure
            lang?.takeIf { it.isNotBlank() }?.let { t.language = Locale.forLanguageTag(it) }
            t.setSpeechRate(rate); t.setPitch(pitch)
            t.stop()
            for (i in from.coerceAtLeast(0) until queue.size) {
                queue[i].chunked(3500).forEach { part -> t.speak(part, TextToSpeech.QUEUE_ADD, null, "$i") }
            }
            ReadAloudService.start(app)
        }
    }

    fun pause() {
        tts?.stop()
        _state.value = _state.value.copy(playing = false)
        ReadAloudService.update(app)
    }

    fun resume() {
        val s = _state.value
        if (s.bookId == null || queue.isEmpty()) return
        play(s.bookId, s.title, s.chapter, queue, s.index.coerceAtLeast(0), lang, ReaderSettings(ttsRate = rate, ttsPitch = pitch))
    }

    fun stop() {
        tts?.stop()
        sleepAt = 0
        _state.value = State()
        if (::app.isInitialized) ReadAloudService.stop(app)
    }

    /** Uyku zamanlayıcısı (dakika); 0 = kapalı. */
    fun sleepIn(minutes: Int) { sleepAt = if (minutes <= 0) 0 else System.currentTimeMillis() + minutes * 60_000L }
    fun sleepLeftMin(): Int = if (sleepAt == 0L) 0 else (((sleepAt - System.currentTimeMillis()) / 60_000) + 1).toInt().coerceAtLeast(0)
}

/** Sesli okuma sürerken uygulamanın kapatılmaması için ön plan hizmeti + kontroller. */
class ReadAloudService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACT_PAUSE -> ReadAloud.pause()
            ACT_PLAY -> ReadAloud.resume()
            ACT_STOP -> { ReadAloud.stop(); stopSelf(); return START_NOT_STICKY }
        }
        val n = build(this)
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(ID, n)
        return START_NOT_STICKY
    }

    companion object {
        private const val CH = "read_aloud"
        private const val ID = 4401
        const val ACT_PAUSE = "pause"; const val ACT_PLAY = "play"; const val ACT_STOP = "stop"

        fun start(ctx: Context) = runCatching { ctx.startForegroundService(Intent(ctx, ReadAloudService::class.java)) }
        fun update(ctx: Context) = runCatching { ctx.getSystemService(NotificationManager::class.java).notify(ID, build(ctx)) }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, ReadAloudService::class.java)) }

        private fun pi(ctx: Context, action: String) = PendingIntent.getService(
            ctx, action.hashCode(), Intent(ctx, ReadAloudService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
        )

        fun build(ctx: Context): android.app.Notification {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CH) == null) nm.createNotificationChannel(NotificationChannel(CH, "Sesli okuma", NotificationManager.IMPORTANCE_LOW))
            val s = ReadAloud.state.value
            val b = NotificationCompat.Builder(ctx, CH)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(s.title.ifBlank { "Sayfa" })
                .setContentText("Sesli okuma" + if (ReadAloud.sleepLeftMin() > 0) " · ${ReadAloud.sleepLeftMin()} dk sonra durur" else "")
                .setOngoing(s.playing)
                .setSilent(true)
                .setContentIntent(PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            if (s.playing) b.addAction(0, "Duraklat", pi(ctx, ACT_PAUSE)) else b.addAction(0, "Devam", pi(ctx, ACT_PLAY))
            b.addAction(0, "Kapat", pi(ctx, ACT_STOP))
            return b.build()
        }
    }
}

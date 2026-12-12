package com.omeronur.sayfa

import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.widget.RemoteViews
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.omeronur.sayfa.data.Book
import com.omeronur.sayfa.data.Cloud
import com.omeronur.sayfa.data.Library
import com.omeronur.sayfa.data.Prefs
import com.omeronur.sayfa.data.ReadAloud
import com.omeronur.sayfa.data.SayfaDb
import com.omeronur.sayfa.data.Translate
import com.omeronur.sayfa.ui.AddSheet
import com.omeronur.sayfa.ui.AppSettingsScreen
import com.omeronur.sayfa.ui.Button
import com.omeronur.sayfa.ui.CatalogScreen
import com.omeronur.sayfa.ui.DriveScreen
import com.omeronur.sayfa.ui.GradientBackground
import com.omeronur.sayfa.ui.HighlightsScreen
import com.omeronur.sayfa.ui.Ink
import com.omeronur.sayfa.ui.LibraryScreen
import com.omeronur.sayfa.ui.Logo
import com.omeronur.sayfa.ui.OnboardingScreen
import com.omeronur.sayfa.ui.PageReaderScreen
import com.omeronur.sayfa.ui.ReaderScreen
import com.omeronur.sayfa.ui.SayfaTheme
import com.omeronur.sayfa.ui.StatsScreen
import com.omeronur.sayfa.ui.VolumeKeys
import com.omeronur.sayfa.ui.WatchFolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate

class SayfaApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        Cloud.init(this)
        ReadAloud.init(this)
        scope.launch { runCatching { Cloud.sync() } }
        scope.launch { runCatching { WatchFolder.scan(this@SayfaApp) } }
    }
}

class MainActivity : FragmentActivity() {
    private val route = mutableStateOf("library")
    private val openId = mutableStateOf<String?>(null)
    private var unlocked = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        if (!Prefs.appLock(this)) unlocked.value = true
        setContent {
            var r by route
            var id by openId
            var adding by rememberSaveable { mutableStateOf(false) }
            var mode by rememberSaveable { mutableStateOf(Prefs.mode(this)) }
            val db = SayfaDb.get(this)

            fun open(b: Book) {
                id = b.id
                r = if (b.format == "pdf" || b.format == "cbz") "page" else "reader"
                lifecycleScope.launch { db.books().update(b.copy(openedAt = System.currentTimeMillis(), shelf = if (b.shelf == "okunacak") "okunuyor" else b.shelf)) }
                pushShortcut(b)
            }

            var crash by rememberSaveable { mutableStateOf(CrashLog.take(this)) }
            crash?.let { text ->
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { crash = null },
                    title = { Text("Sayfa son açılışta kapandı") },
                    text = { Text(text.take(1500), fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)) },
                    confirmButton = { androidx.compose.material3.TextButton({ com.omeronur.sayfa.ui.shareText(this, "Sayfa hata kaydı", text); crash = null }) { Text("Hata kaydını paylaş") } },
                    dismissButton = { androidx.compose.material3.TextButton({ crash = null }) { Text("Kapat") } },
                )
            }
            when {
                mode == null -> OnboardingScreen { mode = Prefs.mode(this) }
                !unlocked.value -> LockScreen { askUnlock("Sayfa'yı aç") { unlocked.value = true } }
                else -> {
                    BackHandler(r != "library") { r = "library" }
                    LaunchedEffect(id, r) {
                        // Paylaşımdan / dosya yöneticisinden gelen kitap
                        if (r == "openId") id?.let { db.books().get(it) }?.let { open(it) } ?: run { r = "library" }
                    }
                    when (r) {
                        "reader" -> ReaderScreen(id!!, onBack = { r = "library"; refreshWidget(this) }, onOpenHighlights = { r = "highlights" })
                        "page" -> PageReaderScreen(id!!, onBack = { r = "library"; refreshWidget(this) })
                        "drive" -> DriveScreen(onBack = { r = "library" }, onOpen = ::open)
                        "catalog" -> CatalogScreen(onBack = { r = "library" }, onOpen = ::open)
                        "highlights" -> HighlightsScreen(onBack = { r = "library" }, onOpenBook = { b, ch -> lifecycleScope.launch { db.books().setPosition(b.id, ch, 0f, b.progress) }; open(b) })
                        "stats" -> StatsScreen(onBack = { r = "settings" })
                        "settings" -> AppSettingsScreen(onBack = { r = "library" }, onStats = { r = "stats" }, onHighlights = { r = "highlights" }, onSignedOut = { r = "library" })
                        "openId" -> Unit
                        else -> {
                            LibraryScreen(
                                onOpen = ::open, onAdd = { adding = true }, onSettings = { r = "settings" },
                                onUnlockHidden = { ok -> askUnlock("Gizli raf", ok) },
                            )
                            if (adding) AddSheet(
                                onDismiss = { adding = false },
                                onDrive = { adding = false; r = "drive" },
                                onCatalog = { adding = false; r = "catalog" },
                                onImported = { b -> adding = false; b?.let(::open) },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** Dosya yöneticisinden "Birlikte aç", paylaş, kısayol ve widget. */
    private fun handle(i: Intent?) {
        i ?: return
        i.getStringExtra("book")?.let { openId.value = it; route.value = "openId"; return }
        val uri: Uri? = when (i.action) {
            Intent.ACTION_VIEW -> i.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") (i.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
            else -> null
        }
        uri ?: return
        lifecycleScope.launch {
            runCatching { Library.import(this@MainActivity, uri) }.onSuccess { openId.value = it.id; route.value = "openId" }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if ((route.value == "reader") && Prefs.reader(this).volumeKeys &&
            (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        ) {
            if (event.action == KeyEvent.ACTION_DOWN) VolumeKeys.tryEmit(if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) 1 else -1)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun askUnlock(title: String, ok: () -> Unit) {
        val auth = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) { ok(); return }
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = ok()
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setAllowedAuthenticators(auth).build())
    }

    private fun pushShortcut(b: Book) = runCatching {
        val sm = getSystemService(ShortcutManager::class.java)
        val s = ShortcutInfo.Builder(this, "continue")
            .setShortLabel(b.title.take(24)).setLongLabel("Devam et: " + b.title.take(40))
            .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
            .setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).putExtra("book", b.id))
            .build()
        sm.dynamicShortcuts = listOf(s)
    }
}

@androidx.compose.runtime.Composable
private fun LockScreen(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    SayfaTheme {
        GradientBackground {
            Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Logo(90.dp)
                Text("Sayfa kilitli", color = Ink, modifier = Modifier.padding(vertical = 16.dp))
                Button("Kilidi aç", onClick = onUnlock)
            }
        }
    }
}

/** Ana ekran widget'ı: kaldığın kitap + bugünkü okuma dakikası. */
class ContinueWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = refreshWidget(ctx)
}

fun refreshWidget(ctx: Context) {
    val app = ctx.applicationContext
    CoroutineScope(Dispatchers.IO).launch {
        val db = SayfaDb.get(app)
        val b = db.books().list().filter { !it.hidden && it.openedAt > 0 }.maxByOrNull { it.openedAt }
        val today = LocalDate.now().toString()
        val min = db.sessions().list().filter { it.day == today }.sumOf { it.seconds } / 60
        val goal = Prefs.dailyGoal(app)
        val mgr = AppWidgetManager.getInstance(app)
        val ids = mgr.getAppWidgetIds(ComponentName(app, ContinueWidget::class.java))
        if (ids.isEmpty()) return@launch
        val v = RemoteViews(app.packageName, R.layout.widget_continue)
        v.setTextViewText(R.id.w_title, b?.title ?: "Sayfa")
        v.setTextViewText(R.id.w_sub, if (b != null) "%${(b.progress * 100).toInt()} · bugün $min/$goal dk" else "Kitap ekle")
        v.setProgressBar(R.id.w_progress, 100, ((b?.progress ?: 0f) * 100).toInt(), false)
        b?.coverPath?.let { p -> runCatching { android.graphics.BitmapFactory.decodeFile(p, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }) }.getOrNull()?.let { v.setImageViewBitmap(R.id.w_cover, it) } }
        val i = Intent(app, MainActivity::class.java).apply { b?.let { putExtra("book", it.id) }; flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP }
        v.setOnClickPendingIntent(R.id.w_root, android.app.PendingIntent.getActivity(app, 7, i, android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT))
        mgr.updateAppWidget(ids, v)
    }
}

@Suppress("unused") private val keepTranslate = Translate

/** Yakalanmamış hataları dosyaya yazar; sonraki açılışta kullanıcıya gösterilir. */
object CrashLog {
    private fun file(ctx: Context) = java.io.File(ctx.filesDir, "crash.txt")
    fun install(ctx: Context) {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val sw = java.io.StringWriter(); e.printStackTrace(java.io.PrintWriter(sw))
                file(ctx).writeText("Sayfa ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}\nThread: ${t.name}\n\n$sw")
            }
            prev?.uncaughtException(t, e)
        }
    }
    fun take(ctx: Context): String? = file(ctx).takeIf { it.exists() }?.let { f -> f.readText().also { f.delete() } }
}

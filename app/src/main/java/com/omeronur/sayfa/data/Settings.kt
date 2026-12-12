package com.omeronur.sayfa.data

import android.content.Context
import org.json.JSONObject

/** Okuma ayarları. Genel ayar telefonda; kitap başına profil veritabanında. */
data class ReaderSettings(
    val fontSize: Int = 19,
    val lineHeight: Float = 1.65f,
    val margin: Int = 22,
    /** serif | sans | mono */
    val font: String = "serif",
    val justify: Boolean = true,
    val hyphenate: Boolean = true,
    /** true: sayfa çevirme, false: kaydırma */
    val paged: Boolean = true,
    /** Yatayda iki sütun */
    val twoColumns: Boolean = true,
    /** cover: kapak renginden koyu gradyan · sepia · black · dim */
    val theme: String = "cover",
    /** Yayıncının yazı tipi/renk/boyut biçimlerini yok say */
    val ignoreStyles: Boolean = true,
    /** Ekran parlaklığı: -1 = sistem */
    val brightness: Float = -1f,
    /** Mavi ışık filtresi gücü 0–0.5 */
    val warmth: Float = 0.1f,
    val volumeKeys: Boolean = true,
    val keepScreenOn: Boolean = true,
    val animation: Boolean = true,
    /** Sesli okuma hızı ve perdesi */
    val ttsRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    /** Hızlı okuma (dakikada kelime) */
    val wpm: Int = 320,
    /** Çeviri: below (altında, iki dilli) · replace (yerine) */
    val translateMode: String = "below",
) {
    fun toJson(): String = JSONObject()
        .put("fontSize", fontSize).put("lineHeight", lineHeight.toDouble()).put("margin", margin).put("font", font)
        .put("justify", justify).put("hyphenate", hyphenate).put("paged", paged).put("twoColumns", twoColumns)
        .put("theme", theme).put("ignoreStyles", ignoreStyles).put("brightness", brightness.toDouble())
        .put("warmth", warmth.toDouble()).put("volumeKeys", volumeKeys).put("keepScreenOn", keepScreenOn)
        .put("animation", animation).put("ttsRate", ttsRate.toDouble()).put("ttsPitch", ttsPitch.toDouble())
        .put("wpm", wpm).put("translateMode", translateMode).toString()

    companion object {
        fun fromJson(s: String?): ReaderSettings {
            if (s.isNullOrBlank()) return ReaderSettings()
            val o = runCatching { JSONObject(s) }.getOrNull() ?: return ReaderSettings()
            val d = ReaderSettings()
            return ReaderSettings(
                o.optInt("fontSize", d.fontSize), o.optDouble("lineHeight", d.lineHeight.toDouble()).toFloat(),
                o.optInt("margin", d.margin), o.optString("font", d.font), o.optBoolean("justify", d.justify),
                o.optBoolean("hyphenate", d.hyphenate), o.optBoolean("paged", d.paged), o.optBoolean("twoColumns", d.twoColumns),
                o.optString("theme", d.theme), o.optBoolean("ignoreStyles", d.ignoreStyles),
                o.optDouble("brightness", d.brightness.toDouble()).toFloat(), o.optDouble("warmth", d.warmth.toDouble()).toFloat(),
                o.optBoolean("volumeKeys", d.volumeKeys), o.optBoolean("keepScreenOn", d.keepScreenOn),
                o.optBoolean("animation", d.animation), o.optDouble("ttsRate", 1.0).toFloat(), o.optDouble("ttsPitch", 1.0).toFloat(),
                o.optInt("wpm", d.wpm), o.optString("translateMode", d.translateMode),
            )
        }
    }
}

/** Uygulama tercihleri. */
object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("sayfa", Context.MODE_PRIVATE)

    fun reader(ctx: Context) = ReaderSettings.fromJson(sp(ctx).getString("reader", null))
    fun setReader(ctx: Context, s: ReaderSettings) = sp(ctx).edit().putString("reader", s.toJson()).apply()

    /** google | local | null (henüz seçilmedi) */
    fun mode(ctx: Context) = sp(ctx).getString("mode", null)
    fun setMode(ctx: Context, m: String) = sp(ctx).edit().putString("mode", m).apply()

    fun dailyGoal(ctx: Context) = sp(ctx).getInt("daily_goal", 20)
    fun setDailyGoal(ctx: Context, m: Int) = sp(ctx).edit().putInt("daily_goal", m).apply()
    fun yearGoal(ctx: Context) = sp(ctx).getInt("year_goal", 24)
    fun setYearGoal(ctx: Context, n: Int) = sp(ctx).edit().putInt("year_goal", n).apply()

    fun watchFolder(ctx: Context) = sp(ctx).getString("watch_folder", null)
    fun setWatchFolder(ctx: Context, uri: String?) = sp(ctx).edit().putString("watch_folder", uri).apply()
    fun seenInFolder(ctx: Context): Set<String> = sp(ctx).getStringSet("watch_seen", emptySet())!!
    fun setSeenInFolder(ctx: Context, s: Set<String>) = sp(ctx).edit().putStringSet("watch_seen", s).apply()

    fun appLock(ctx: Context) = sp(ctx).getBoolean("app_lock", false)
    fun setAppLock(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("app_lock", v).apply()

    fun opdsFeeds(ctx: Context): List<String> = sp(ctx).getString("opds", null)?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
    fun setOpdsFeeds(ctx: Context, l: List<String>) = sp(ctx).edit().putString("opds", l.joinToString("\n")).apply()
}

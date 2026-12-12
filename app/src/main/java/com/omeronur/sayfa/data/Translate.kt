package com.omeronur.sayfa.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Google Çeviri (çevrimiçi). Kaynak dil otomatik bulunur. */
object Translate {
    /** Son çevirinin kaynak dili (ör. "en"). */
    @Volatile var detected: String? = null
        private set

    suspend fun one(text: String, target: String = "tr"): String = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext text
        chunks(text).joinToString(" ") { gtx(it, target) }
    }

    /** Paragraflar: en fazla 4 istek aynı anda; her biri bittikçe [onEach]. */
    suspend fun many(texts: List<String>, target: String = "tr", onEach: (Int, String) -> Unit = { _, _ -> }): List<String> = coroutineScope {
        val gate = Semaphore(4)
        texts.mapIndexed { i, t -> async { gate.withPermit { runCatching { one(t, target) }.getOrDefault(t).also { onEach(i, it) } } } }.awaitAll()
    }

    private fun gtx(text: String, target: String): String {
        val c = URL("https://translate.googleapis.com/translate_a/single?client=gtx&dt=t&sl=auto&tl=$target").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 8000; c.readTimeout = 15000
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
        try {
            c.outputStream.use { it.write(("q=" + URLEncoder.encode(text, "UTF-8")).toByteArray()) }
            if (c.responseCode != 200) error("Çeviri servisi: HTTP ${c.responseCode}")
            val arr = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
            detected = arr.optString(2).takeIf { it.isNotBlank() && it != "null" } ?: detected
            val segs = arr.getJSONArray(0)
            return buildString { for (i in 0 until segs.length()) segs.optJSONArray(i)?.optString(0)?.let { if (it != "null") append(it) } }
        } finally {
            c.disconnect()
        }
    }

    private fun chunks(text: String, max: Int = 4500): List<String> {
        if (text.length <= max) return listOf(text)
        val out = mutableListOf<String>(); val sb = StringBuilder()
        Regex("(?<=[.!?…])\\s+").split(text).forEach { s ->
            if (sb.length + s.length + 1 > max && sb.isNotEmpty()) { out += sb.toString(); sb.clear() }
            if (sb.isNotEmpty()) sb.append(' '); sb.append(s)
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out
    }
}

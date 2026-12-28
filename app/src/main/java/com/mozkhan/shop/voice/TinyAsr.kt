package com.mozkhan.shop.voice

import org.json.JSONArray

/**
 * Telegram's TinyASR engine (https://github.com/dkaraush/tinyasr, GPL-3.0-or-later), built into libtinyasr_jni.so by
 * native/tinyasr/build.sh. Handles are native pointers; one session belongs to one thread.
 */
internal object TinyAsr {
    /** only when first needed: unit tests run without the native library */
    fun ensureLoaded() = System.loadLibrary("tinyasr_jni")

    external fun load(asrPath: String, vadPath: String, threads: Int): Long
    external fun free(model: Long)
    external fun sessionNew(model: Long, context: ByteArray): Long
    /** 16 kHz mono in [-1, 1]; returns the engine's events as UTF-8 JSON */
    external fun push(session: Long, pcm: FloatArray, n: Int): ByteArray
    external fun finish(session: Long): ByteArray
    external fun sessionFree(session: Long)
}

/** The text of a session, built from the engine's events (pure, unit tested). */
class Transcript {
    private val done = ArrayList<String>()
    private var open = emptyList<String>()

    /** finished words only */
    val committed: String get() = done.joinToString(" ")
    /** everything heard so far, the still changing words included */
    val text: String get() = (done + open).joinToString(" ")

    /** Applies one batch of events; true when the engine says the sentence has ended. */
    fun apply(json: String): Boolean {
        if (json.isBlank()) return false
        var ended = false
        val events = JSONArray(json)
        for (i in 0 until events.length()) {
            val e = events.getJSONObject(i)
            when (e.optString("type")) {
                "commit" -> { done += words(e.optJSONArray("words")); open = emptyList() }
                "replace" -> { done.clear(); done += words(e.optJSONArray("words")); open = emptyList() }
                "partial" -> open = words(e.optJSONArray("open")) + words(e.optJSONArray("tail"))
                "eou" -> ended = e.optDouble("p", 0.0) > 0.5
            }
        }
        return ended
    }

    private fun words(a: JSONArray?): List<String> = if (a == null) emptyList() else
        (0 until a.length()).map { a.getJSONObject(it).optString("text").trim().removeSuffix("...") }.filter { it.isNotEmpty() }
}

package com.mozkhan.shop.voice

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * Offline Persian speech recognition with Telegram's TinyASR and its Persian model (GPL-3.0-or-later). Nothing is
 * sent anywhere: audio never leaves the phone.
 *
 * The model is not inside the APK (every update would cost everyone its size again): it is downloaded once, checked
 * against its SHA-256 and unpacked to files/voice/tinyasr. Shops without good internet can pick the same file.
 * The small voice-activity model ships with the app.
 */
object VoiceEngine {
    const val MODEL_NAME = "fa.tzf.gz"
    private const val MODEL_URL =
        "https://raw.githubusercontent.com/dkaraush/tinyasr/39021c5372df3d311c9968583c60331e03ab097b/models/$MODEL_NAME"
    private const val MODEL_SHA256 = "aaec798b1752cac92070a21f76ade1eb5773d118990345006f92891978a81514"
    /** download size, and what it takes on the phone once unpacked */
    const val MODEL_MB = 36
    const val INSTALLED_MB = 40
    private const val RATE = 16000

    sealed class State {
        object Missing : State()
        data class Downloading(val progress: Float) : State()
        object Installing : State()
        object Installed : State()
        object Loading : State()
        object Ready : State()
        data class Failed(val message: String) : State()
    }

    private val _state = MutableStateFlow<State>(State.Missing)
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile private var model = 0L
    private val lock = Mutex()
    /** held while native code uses the model, so it is never freed under a running recognition */
    private val native = Any()
    @Volatile private var running: Session? = null

    private fun dir(ctx: Context) = File(ctx.filesDir, "voice/tinyasr")
    private fun modelFile(ctx: Context) = File(dir(ctx), "fa.tzf")
    fun installed(ctx: Context) = modelFile(ctx).isFile

    /** Updates [state] from what is on disk (call when a screen opens). */
    fun refresh(ctx: Context) {
        File(ctx.filesDir, "voice/fa").takeIf { it.exists() }?.deleteRecursively() // the model of the engine used before
        val s = _state.value
        if (s is State.Downloading || s is State.Installing || s is State.Loading) return
        _state.value = when {
            model != 0L -> State.Ready
            installed(ctx) -> State.Installed
            s is State.Failed -> s
            else -> State.Missing
        }
    }

    // ------------------------------------------------------------------ install
    suspend fun download(ctx: Context): Result<Unit> = withContext(Dispatchers.IO) {
        lock.withLock {
            runCatching {
                val part = File(ctx.cacheDir, "$MODEL_NAME.part")
                _state.value = State.Downloading(0f)
                val c = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000; readTimeout = 30_000; instanceFollowRedirects = true
                }
                try {
                    if (c.responseCode !in 200..299) error("سرور مدل پاسخ ${c.responseCode} داد")
                    val total = c.contentLengthLong.takeIf { it > 0 } ?: (MODEL_MB * 1_000_000L)
                    val md = MessageDigest.getInstance("SHA-256")
                    c.inputStream.use { input ->
                        part.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var done = 0L
                            var lastPct = -1
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n); md.update(buf, 0, n); done += n
                                val pct = (done * 100 / total).toInt()
                                if (pct != lastPct) { lastPct = pct; _state.value = State.Downloading((done.toFloat() / total).coerceIn(0f, 1f)) }
                            }
                        }
                    }
                    val hex = md.digest().joinToString("") { "%02x".format(it) }
                    if (hex != MODEL_SHA256) { part.delete(); error("فایل دانلودشده سالم نیست؛ دوباره امتحان کنید") }
                } finally { c.disconnect() }
                install(ctx) { part.inputStream() }
                part.delete()
                Unit
            }.onFailure { _state.value = State.Failed(it.message ?: "دانلود مدل ناموفق بود") }
        }
    }

    /** The model picked from a file: fa.tzf.gz as downloaded, or unpacked. */
    suspend fun importModel(ctx: Context, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        lock.withLock {
            runCatching {
                install(ctx) { ctx.contentResolver.openInputStream(uri) ?: error("فایل باز نشد") }
            }.onFailure { _state.value = State.Failed(it.message ?: "نصب مدل ناموفق بود") }
        }
    }

    /** Unpacks next to the target, checks the format mark, then swaps it in. */
    internal fun install(ctx: Context, open: () -> InputStream) {
        _state.value = State.Installing
        unload()
        val target = modelFile(ctx)
        dir(ctx).mkdirs()
        val tmp = File(dir(ctx), "fa.tmp")
        try {
            open().buffered().use { raw ->
                raw.mark(2)
                val gzip = raw.read() == 0x1f && raw.read() == 0x8b
                raw.reset()
                val input = if (gzip) GZIPInputStream(raw) else raw
                tmp.outputStream().use { input.copyTo(it) }
            }
            val mark = ByteArray(3)
            tmp.inputStream().use { it.read(mark) }
            if (String(mark) != "TZF") error("این فایل مدل گفتار فارسی (fa.tzf) نیست")
            target.delete()
            if (!tmp.renameTo(target)) error("ذخیرهٔ مدل ناموفق بود")
        } finally { tmp.delete() }
        _state.value = State.Installed
    }

    fun delete(ctx: Context) {
        unload()
        dir(ctx).deleteRecursively()
        _state.value = State.Missing
    }

    private fun unload() {
        running?.stop()
        synchronized(native) {
            if (model != 0L) TinyAsr.free(model)
            model = 0L
        }
    }

    // ------------------------------------------------------------------ recognition
    /** Loads the model once (a moment on first use). */
    private suspend fun load(ctx: Context): Long = withContext(Dispatchers.IO) {
        lock.withLock {
            if (model != 0L) return@withLock model
            if (!installed(ctx)) error("مدل صوتی نصب نشده است")
            _state.value = State.Loading
            runCatching {
                val vad = File(dir(ctx), "silero_vad.onnx")
                if (!vad.isFile || vad.length() == 0L) ctx.assets.open("silero_vad.onnx").use { i -> vad.outputStream().use { i.copyTo(it) } }
                TinyAsr.ensureLoaded()
                TinyAsr.load(modelFile(ctx).absolutePath, vad.absolutePath, Runtime.getRuntime().availableProcessors().coerceIn(1, 3) - 1)
            }
                .onSuccess { model = it; _state.value = State.Ready }
                .onFailure { _state.value = State.Failed("بارگذاری مدل ناموفق: ${it.message}") }
                .getOrThrow()
        }
    }

    /** What was heard: the best text and other likely readings (most likely first). */
    data class Heard(val text: String, val alternatives: List<String>)

    /**
     * [continuous] = keep listening across pauses (product definition) and join the sentences, until [Session.stop],
     * a spoken stop word ("تمام" / "تأیید") or [maxMs]. Otherwise the first finished sentence is the answer.
     * [hints] = words the shop really uses (product names, commands): recognition leans towards them.
     */
    data class Options(
        val continuous: Boolean = false,
        val maxMs: Long = 15_000,
        val hints: Collection<String> = emptyList(),
        val stopWords: Set<String> = emptySet(),
    )

    class Session internal constructor() {
        @Volatile internal var stopRequested = false
        /** Finish now: what was said so far becomes the answer. */
        fun stop() { stopRequested = true }
    }

    /** The words the shop uses, as the text that biases recognition towards them. */
    internal fun context(hints: Collection<String>): String {
        val sb = StringBuilder()
        for (h in LinkedHashSet(hints)) {
            if (h.isBlank()) continue
            if (sb.length + h.length > 4000) break
            if (sb.isNotEmpty()) sb.append("، ")
            sb.append(h.trim())
        }
        return sb.toString()
    }

    /** One command (or one dictation). Callbacks arrive on the main thread. */
    @android.annotation.SuppressLint("MissingPermission") // the screens ask for RECORD_AUDIO before calling this
    suspend fun listen(
        ctx: Context,
        opt: Options,
        onPartial: (String) -> Unit,
        onFinal: (Heard) -> Unit,
        onError: (String) -> Unit,
    ): Session? {
        runCatching { load(ctx) }.getOrElse { onError(it.message ?: "مدل آماده نیست"); return null }
        val session = Session()
        running?.stop()
        running = session
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        Thread({ synchronized(native) { decode(opt, session, main, onPartial, onFinal, onError) } }, "voice").start()
        return session
    }

    private fun decode(
        opt: Options, session: Session, main: android.os.Handler,
        onPartial: (String) -> Unit, onFinal: (Heard) -> Unit, onError: (String) -> Unit,
    ) {
        var asr = 0L
        var rec: android.media.AudioRecord? = null
        try {
            if (model == 0L) error("مدل آماده نیست")
            asr = TinyAsr.sessionNew(model, context(opt.hints).toByteArray())
            val ch = android.media.AudioFormat.CHANNEL_IN_MONO
            val enc = android.media.AudioFormat.ENCODING_PCM_16BIT
            val min = android.media.AudioRecord.getMinBufferSize(RATE, ch, enc)
            // ten seconds of room: a slow phone falls behind for a moment without losing words
            val r = android.media.AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, ch, enc, maxOf(min, RATE * 2 * 10))
            rec = r
            if (r.state != android.media.AudioRecord.STATE_INITIALIZED) error("میکروفون در دسترس نیست (برنامهٔ دیگری از آن استفاده می‌کند؟)")
            r.startRecording()

            val buf = ShortArray(1600) // 0.1 s
            val pcm = FloatArray(1600)
            val said = Transcript()
            val t0 = System.currentTimeMillis()
            var shown = ""
            val endpoint = Endpoint()
            var samples = 0L

            /** text before the first stop word, and whether one was said */
            fun cutAtStopWord(s: String): Pair<String, Boolean> {
                if (opt.stopWords.isEmpty()) return s to false
                val t = VoiceParser.norm(s).split(' ').filter { it.isNotEmpty() }
                val idx = t.indexOfFirst { it in opt.stopWords }
                return if (idx < 0) s to false else t.take(idx).joinToString(" ") to true
            }

            while (!session.stopRequested && System.currentTimeMillis() - t0 < opt.maxMs) {
                val n = r.read(buf, 0, buf.size)
                if (n < 0) error("خواندن صدا از میکروفون ناموفق بود")
                if (n == 0) continue
                for (i in 0 until n) pcm[i] = buf[i] / 32768f
                val ended = said.apply(String(TinyAsr.push(asr, pcm, n)))
                val now = said.text
                if (now != shown && now.isNotBlank()) { shown = now; main.post { onPartial(now) } }
                if (cutAtStopWord(said.committed).second) break
                samples += n
                if (!opt.continuous && endpoint.over(now, ended, samples * 1000 / RATE)) break
            }

            // ended by a pause, the user, a stop word or the time limit: the engine settles the last words
            said.apply(String(TinyAsr.finish(asr)))
            val text = cutAtStopWord(said.text).first.trim()
            main.post { if (text.isEmpty()) onError("چیزی شنیده نشد؛ دوباره بگویید") else onFinal(Heard(text, listOf(text))) }
        } catch (e: Throwable) {
            val msg = e.message ?: e.javaClass.simpleName
            main.post { onError(msg) }
        } finally {
            runCatching { rec?.stop() }
            runCatching { rec?.release() }
            if (asr != 0L) TinyAsr.sessionFree(asr)
            if (running === session) running = null
        }
    }
}

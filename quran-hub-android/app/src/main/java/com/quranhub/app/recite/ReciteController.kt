package com.quranhub.app.recite

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.quranhub.app.data.AyahRef
import dev.tilawa.Passage
import dev.tilawa.SessionPolicy
import dev.tilawa.Tilawa
import dev.tilawa.TilawaException
import dev.tilawa.TilawaOptions
import dev.tilawa.TilawaSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.LinkedBlockingQueue
import kotlin.math.log10

/** A word as Tilawa numbers it (1-based within the ayah, Tanzil Uthmani segmentation). */
data class WordRef(val surah: Int, val ayah: Int, val word: Int) {
    val ayahRef get() = AyahRef(surah, ayah)

    /** The same word in the page layout's numbering (QPC), which joins four word pairs Tanzil splits. */
    val layoutWord: Int get() {
        val joined = LAYOUT_JOINS[surah * 1000 + ayah] ?: return word
        return if (word > joined) word - 1 else word
    }

    companion object {
        /** (surah, ayah) → the first word of a pair the page layout writes as one word (بعد ما, إل ياسين). */
        private val LAYOUT_JOINS = mapOf(2_181 to 3, 8_006 to 4, 13_037 to 8, 37_130 to 3)

        fun of(o: JSONObject?) = o?.let { WordRef(it.getInt("surah"), it.getInt("ayah"), it.getInt("word")) }
    }
}

/** A possible mistake from the checker, latest state. */
data class Mistake(val id: String, val word: WordRef, val errorClass: String, val state: String, val expected: String?) {
    val confirmed get() = state == "confirmed"
}

/**
 * Recite and check and Test me: microphone (or a WAV, for testing) → Tilawa's Android SDK (its engine in QuickJS, the
 * v3 model in ONNX Runtime), with the position and mistakes as Compose state for the reader. One take at a time.
 */
@SuppressLint("StaticFieldLeak")
object ReciteController {
    sealed interface Status {
        data object Idle : Status
        data object Loading : Status
        data object Listening : Status
        /** Mic stopped; the engine is deciding the open mistakes. */
        data object Finishing : Status
        data object Ended : Status
        data class Error(val message: String) : Status
    }

    var status by mutableStateOf<Status>(Status.Idle); private set
    /** Tracker state: acquiring, locked, ambiguous or lost. */
    var tracker by mutableStateOf("acquiring"); private set
    /** The word the reciter is on (once the tracker has locked). */
    var current by mutableStateOf<WordRef?>(null); private set
    /**
     * Every word the tracker is considering, best first, including before it locks (acquiring, or ambiguous
     * between places that sound alike). Test me, which knows the ayah to expect, uses these to show words at once.
     */
    var candidates by mutableStateOf<List<WordRef>>(emptyList()); private set
    /** Input level in dBFS, for the meter. */
    var level by mutableFloatStateOf(-90f); private set
    /** Mistakes by checker id; resolved and uncertain ones are dropped. */
    val mistakes = mutableStateMapOf<String, Mistake>()
    /** The declared passage (surah, from ayah, to ayah). */
    var passage by mutableStateOf<Triple<Int, Int, Int>?>(null); private set

    val active get() = status == Status.Loading || status == Status.Listening || status == Status.Finishing

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    /** The engine (model + reference, a few seconds to load): kept between takes, for the tier it was made with. */
    private var tilawa: Tilawa? = null
    private var tilawaTier: String? = null
    private var loading: Deferred<Tilawa>? = null
    private var session: TilawaSession? = null
    private var recorder: Thread? = null
    private var worker: Thread? = null
    @Volatile private var recording = false
    private val queue = LinkedBlockingQueue<FloatArray>()
    private val END = FloatArray(0)

    /** Starts a take on [passage]; [wav] replaces the microphone (16 kHz mono PCM16, debug). */
    fun start(context: Context, passage: Triple<Int, Int, Int>, wav: File? = null) {
        stop(discard = true)
        val downloads = ReciteDownloads.get(context)
        if (!downloads.ready) { status = Status.Error("model not downloaded"); return }
        status = Status.Loading
        tracker = "acquiring"; current = null; candidates = emptyList(); level = -90f; mistakes.clear()
        this.passage = passage
        val app = context.applicationContext
        val generation = ++takes
        val relaxed = HifzPrefs.get(app).strictness == Strictness.Relaxed
        scope.launch {
            try {
                val engine = engine(app, downloads.tierName)
                if (generation != takes) return@launch
                val s = engine.startMemorization(Passage(passage.first, passage.second, passage.third),
                    SessionPolicy(confirm = if (relaxed) SessionPolicy.Confirm.AfterNextWord else null))
                if (generation != takes) { s.dispose(); return@launch }
                session = s
                // Events arrive on the engine thread; the reader's state changes on the main thread.
                launch { s.events.collect { e -> val json = JSONObject(e.json); main.post { if (generation == takes) handle(json) } } }
                status = Status.Listening
                startAudio(s, wav, generation)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "start", e)
                if (generation == takes) status = Status.Error((e as? TilawaException)?.name ?: e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** The loaded engine for [tier], loading it (once) if needed. Telemetry off: nothing leaves the phone. */
    private suspend fun engine(app: Context, tier: String): Tilawa {
        tilawa?.let { if (tilawaTier == tier) return it }
        releaseEngine()
        val job = loading ?: scope.async {
            Tilawa.create(app, TilawaOptions(tier = tier, models = "v3", telemetry = false))
        }.also { loading = it }
        return try {
            job.await().also { tilawa = it; tilawaTier = tier }
        } finally {
            if (loading === job) loading = null
        }
    }

    /** Lets the engine go (another model size, or the files deleted). */
    fun releaseEngine() {
        val t = tilawa ?: return
        tilawa = null; tilawaTier = null
        scope.launch { runCatching { t.dispose() } }
    }

    private var takes = 0

    /** Stops listening; the engine then decides open mistakes and the take ends. [discard] drops it at once. */
    fun stop(discard: Boolean = false) {
        if (discard) {
            takes++
            recording = false
            queue.clear()
            worker?.interrupt()
            release()
            status = Status.Idle
            mistakes.clear(); current = null; candidates = emptyList(); passage = null
            return
        }
        if (status != Status.Listening) return
        status = Status.Finishing
        recording = false
    }

    private fun release() {
        session?.dispose(); session = null
        worker = null
        recorder = null
    }

    private fun handle(e: JSONObject) {
        when (e.optString("type")) {
            "position" -> {
                tracker = e.optString("state", tracker)
                val word = WordRef.of(e.optJSONObject("expected"))
                    ?: e.optJSONArray("observed")?.optJSONObject(0)?.optJSONObject("word")?.let { WordRef.of(it) }
                if (word != null && tracker == "locked") current = word
                // The places the tracker weighs, best first: observed, then (while ambiguous) its other hypotheses.
                candidates = listOfNotNull(e.optJSONArray("observed"), e.optJSONArray("hypotheses")).flatMap { a ->
                    (0 until a.length()).mapNotNull { WordRef.of(a.optJSONObject(it)?.optJSONObject("word")) }
                }.distinct()
            }
            "checker" -> {
                val id = e.getString("id")
                val state = e.getString("state")
                val word = WordRef.of(e.getJSONObject("location")) ?: return
                Log.i(TAG, "checker $state ${e.getString("errorClass")} $word")
                if (state == "resolved" || state == "uncertain") mistakes.remove(id)
                else mistakes[id] = Mistake(id, word, e.getString("errorClass"), state, e.optString("expected").ifEmpty { null })
            }
        }
    }

    /** Audio (microphone or WAV) → the session, one push at a time; at the end the session decides what is open. */
    private fun startAudio(session: TilawaSession, wav: File?, generation: Int) {
        queue.clear()
        recording = true
        worker = Thread {
            try {
                var seconds = 0.0
                while (true) {
                    val chunk = queue.take()
                    if (chunk === END) break
                    runBlocking { session.pushAudio(chunk, SAMPLE_RATE) }
                    seconds += chunk.size.toDouble() / SAMPLE_RATE
                }
                runBlocking { session.end() }
                Log.i(TAG, "listener done: ${"%.2f".format(seconds)} s")
                main.post {
                    if (generation != takes) return@post
                    status = Status.Ended
                    release()
                }
            } catch (_: InterruptedException) {
            } catch (e: Throwable) {
                if (generation != takes) return@Thread
                Log.e(TAG, "listener", e)
                main.post { if (generation == takes) status = Status.Error((e as? TilawaException)?.name ?: e.message ?: e.javaClass.simpleName) }
            }
        }.apply { name = "recite-listener"; start() }
        recorder = Thread {
            try {
                if (wav != null) readWav(wav) else readMic()
            } catch (e: Throwable) {
                Log.e(TAG, "audio", e)
                main.post { status = Status.Error(e.message ?: "microphone") }
            } finally {
                queue.put(END)
            }
        }.apply { name = "recite-audio"; start() }
    }

    private fun readMic() {
        val rate = SAMPLE_RATE
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        @SuppressLint("MissingPermission")
        val record = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, rate * 2 * 2))
        if (record.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("microphone unavailable")
        val buf = ShortArray(rate / 10)
        record.startRecording()
        try {
            while (recording) {
                val n = record.read(buf, 0, buf.size)
                if (n <= 0) continue
                queue.put(toFloat(buf, n))
            }
        } finally {
            record.stop(); record.release()
        }
    }

    /** Debug: a 16 kHz mono PCM16 WAV, as fast as the listener takes it. */
    private fun readWav(file: File) {
        RandomAccessFile(file, "r").use { f ->
            // RIFF chunks after the 12-byte header: skip to "data".
            var pos = 12L
            var size = 0
            while (pos + 8 <= f.length()) {
                f.seek(pos)
                val id = ByteArray(4).also { f.readFully(it) }.decodeToString()
                size = Integer.reverseBytes(f.readInt())
                if (id == "data") break
                pos += 8 + size + (size and 1)
            }
            val bytes = ByteArray(minOf(size.toLong(), f.length() - pos - 8).toInt()).also { f.seek(pos + 8); f.readFully(it) }
            val all = ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
            var i = 0
            while (i < all.size && recording) {
                val n = minOf(4800, all.size - i)
                queue.put(toFloat(all.copyOfRange(i, i + n), n))
                i += n
            }
        }
    }

    private fun toFloat(buf: ShortArray, n: Int): FloatArray {
        val out = FloatArray(n)
        var e = 0.0
        for (i in 0 until n) { val v = buf[i] / 32768f; out[i] = v; e += v * v }
        val db = (10 * log10(e / n + 1e-12)).toFloat()
        android.os.Handler(android.os.Looper.getMainLooper()).post { level = db }
        return out
    }

    private const val TAG = "Recite"
    private const val SAMPLE_RATE = 16_000
}

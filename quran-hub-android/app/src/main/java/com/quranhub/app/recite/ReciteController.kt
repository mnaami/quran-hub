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
 * Recite and check: microphone (or a WAV, for testing) → [Listener] (ONNX Runtime) → [TilawaEngine], with the
 * position and mistakes as Compose state for the reader. One take at a time.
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

    private var engine: TilawaEngine? = null
    private var model: OrtModel? = null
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
        val tier = downloads.tier
        val manifest = tier.manifest
        val app = context.applicationContext
        val generation = ++takes
        // The model (ONNX Runtime) and the engine (WebView + reference index) load at the same time; listening
        // starts once both are ready.
        var engineReady = false
        fun begin() {
            if (generation != takes || !engineReady || model == null || status != Status.Loading) return
            engine?.start(passage, confirmAfterNextWord = HifzPrefs.get(app).strictness == Strictness.Relaxed)
            status = Status.Listening
            startAudio(Listener(manifest, model!!), wav)
        }
        engine = TilawaEngine(app, downloads.local(ReciteDownloads.REFERENCE), manifest, object : TilawaEngine.Callbacks {
            override fun onReady() { engineReady = true; begin() }
            override fun onError(message: String) { Log.w(TAG, "engine: $message"); status = Status.Error(message) }
            override fun onEvent(event: JSONObject) = handle(event)
            override fun onEnded(mistakes: String) {
                Log.i(TAG, "ended: $mistakes")
                status = Status.Ended
                release()
            }
        })
        Thread {
            val m = runCatching { OrtModel(downloads.local(tier.file), manifest) }
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (generation != takes) { m.getOrNull()?.close(); return@post }
                m.onFailure { status = Status.Error(it.message ?: "model"); return@post }
                model = m.getOrThrow()
                begin()
            }
        }.start()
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
        engine?.close(); engine = null
        val m = model; model = null
        // The worker may still be inside a model call; close once it is done.
        val w = worker; worker = null
        Thread { w?.join(2000); m?.close() }.start()
        recorder = null
    }

    private fun handle(e: JSONObject) {
        when (e.optString("type")) {
            "position" -> {
                tracker = e.optString("state", tracker)
                val word = WordRef.of(e.optJSONObject("expected"))
                    ?: e.optJSONArray("observed")?.optJSONObject(0)?.optJSONObject("word")?.let { WordRef.of(it) }
                if (word != null && tracker == "locked") current = word
                val observed = e.optJSONArray("observed")
                candidates = if (observed == null) emptyList()
                else (0 until observed.length()).mapNotNull { WordRef.of(observed.optJSONObject(it)?.optJSONObject("word")) }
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

    @SuppressLint("MissingPermission")
    private fun startAudio(listener: Listener, wav: File?) {
        queue.clear()
        recording = true
        val engine = engine ?: return
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        worker = Thread {
            try {
                while (true) {
                    val chunk = queue.take()
                    if (chunk === END) break
                    listener.push(chunk)?.let { engine.push(it) }
                }
                listener.end()?.let { engine.push(it) }
                Log.i(TAG, "listener done: ${listener.seconds} s")
                engine.end()
            } catch (_: InterruptedException) {
            } catch (e: Throwable) {
                Log.e(TAG, "listener", e)
                main.post { status = Status.Error(e.message ?: e.javaClass.simpleName) }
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
        val rate = Fbank.SAMPLE_RATE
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
}

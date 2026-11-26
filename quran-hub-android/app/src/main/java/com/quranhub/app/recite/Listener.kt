package com.quranhub.app.recite

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** The model's `manifest.json` fields the listener needs (Tilawa `runtime/model.ts`). */
data class ModelManifest(
    val id: String,
    val inventory: String,
    /** Token `i + 1` is `tokens[i]`; 0 is the CTC blank. */
    val tokens: String,
    val sampleRate: Int,
    val frameMs: Int,
    val mels: Int,
    val padValue: Float,
    /** Fbank frames per call and frames to advance by. */
    val window: Int,
    val shift: Int,
    val states: List<StateSpec>,
    val sha256: String,
    /** The JSON as published, handed to the engine unchanged. */
    val json: JSONObject,
) {
    data class StateSpec(val name: String, val shape: LongArray, val isLong: Boolean) {
        val size: Int get() = shape.fold(1L) { a, b -> a * b }.toInt()
    }

    companion object {
        fun parse(m: JSONObject): ModelManifest {
            val fbank = m.getJSONObject("fbank")
            val states = m.getJSONArray("states").let { a ->
                (0 until a.length()).map { i ->
                    val s = a.getJSONObject(i)
                    val shape = s.getJSONArray("shape").let { d -> LongArray(d.length()) { d.getLong(it) } }
                    StateSpec(s.getString("name"), shape, s.getString("dtype") == "int64")
                }
            }
            return ModelManifest(
                id = m.getString("id"), inventory = m.getString("inventory"), tokens = m.getString("tokens"),
                sampleRate = m.getInt("sampleRate"), frameMs = m.getInt("frameMs"),
                mels = fbank.getInt("mels"), padValue = fbank.getDouble("padValue").toFloat(),
                window = m.getInt("window"), shift = m.getInt("shift"), states = states,
                sha256 = m.getString("sha256"), json = m,
            )
        }
    }
}

/** One call of the streaming model: features plus states in, log-probs plus new states out. */
interface StreamingModel {
    /** [x] is `window × mels`; [states] in manifest order (FloatArray or LongArray). */
    fun run(x: FloatArray, states: List<Any>): Output
    class Output(val logProbs: FloatArray, val states: List<Any>)
}

/** A decoded phoneme run, in 40 ms output frames (Tilawa `DecodedPhoneme`). */
class DecodedPhoneme(val p: String, val start: Int, var end: Int, var conf: Double)

/** A chunk of listener output (Tilawa `PhonemeEvidence`), serialised for the engine. */
class PhonemeEvidence(
    val inventory: String,
    val frameMs: Int,
    val phonemes: List<DecodedPhoneme>,
    val posteriors: Posteriors?,
) {
    class Posteriors(val k: Int, val startFrame: Int, val nFrames: Int, val ids: IntArray, val probs: DoubleArray)

    fun toJson(): String = JSONObject().apply {
        put("inventory", inventory)
        put("frameMs", frameMs)
        put("phonemes", JSONArray().apply {
            phonemes.forEach { put(JSONObject().put("p", it.p).put("start", it.start).put("end", it.end).put("conf", it.conf)) }
        })
        posteriors?.let { p ->
            put("posteriors", JSONObject().put("k", p.k).put("startFrame", p.startFrame).put("nFrames", p.nFrames)
                .put("ids", JSONArray().apply { p.ids.forEach { put(it) } })
                .put("probs", JSONArray().apply { p.probs.forEach { put(it) } }))
        }
    }.toString()
}

/**
 * Streaming phoneme listener, a port of Tilawa's `runtime/listener.ts` (MIT): fbank, then the streaming Zipformer one
 * window at a time, then a greedy CTC decode with top-k posteriors (the checker's local-window check reads them).
 * Takes 16 kHz audio (the app records at 16 kHz, so no resampler). Not thread-safe: call from one thread.
 */
class Listener(private val manifest: ModelManifest, private val model: StreamingModel, private val k: Int = 5) {
    private val fbank = Fbank()
    private val vocab = manifest.tokens.length + 1
    private var states: List<Any> = manifest.states.map { if (it.isLong) LongArray(it.size) else FloatArray(it.size) }
    private var feats = ArrayList<FloatArray>()
    private var consumed = 0
    private var fbankFrames = 0
    private var outFrames = 0
    private var emitted = 0
    private var prev = 0
    private var open: DecodedPhoneme? = null
    private var carried = false
    private var done = ArrayList<DecodedPhoneme>()
    private val ids = ArrayList<Int>()
    private val probs = ArrayList<Double>()

    /** Output frames before this one are final. */
    val decoded: Int get() = emitted

    /** Audio seconds heard so far. */
    val seconds: Double get() = fbankFrames / 100.0

    fun push(samples: FloatArray): PhonemeEvidence? {
        val f = fbank.push(samples)
        fbankFrames += f.size
        feats.addAll(f)
        drain()
        return flush(false)
    }

    fun end(): PhonemeEvidence? {
        val total = outputsFor(fbankFrames)
        val pad = FloatArray(manifest.mels) { manifest.padValue }
        while (outFrames < total) {
            while (feats.size - consumed < manifest.window) feats.add(pad)
            step(feats.subList(consumed, consumed + manifest.window), total - outFrames)
            consumed += manifest.shift
        }
        return flush(true)
    }

    private fun outputsFor(frames: Int) = Math.floorDiv(Math.floorDiv(frames - 7, 2) + 1, 2)

    private fun drain() {
        while (feats.size - consumed >= manifest.window) {
            step(feats.subList(consumed, consumed + manifest.window), Int.MAX_VALUE)
            consumed += manifest.shift
        }
        if (consumed > 4 * manifest.window) {
            feats = ArrayList(feats.subList(consumed, feats.size))
            consumed = 0
        }
    }

    private fun step(window: List<FloatArray>, keep: Int) {
        val mels = manifest.mels
        val x = FloatArray(manifest.window * mels)
        window.forEachIndexed { i, f -> f.copyInto(x, i * mels) }
        val out = model.run(x, states)
        states = out.states
        val lp = out.logProbs
        val n = min(keep, lp.size / vocab)
        for (t in 0 until n) {
            val top = topK(lp, t * vocab, vocab, k)
            for ((id, p) in top) { ids += id; probs += round4(p) }
            val (id, p) = top[0]
            val frame = outFrames + t
            val o = open
            if (id != 0 && id == prev && o != null) {
                o.end = frame
                o.conf = max(o.conf, round4(p))
            } else if (!(id != 0 && id == prev && carried)) {
                if (o != null) done += o
                open = if (id != 0) DecodedPhoneme(manifest.tokens[id - 1].toString(), frame, frame, round4(p)) else null
                carried = false
            }
            if (id != prev) carried = false
            prev = id
        }
        outFrames += n
        // A run still open at the window's end goes out with it.
        open?.let { done += it; open = null; carried = true }
    }

    private fun flush(final: Boolean): PhonemeEvidence? {
        if (final) open?.let { done += it; open = null }
        val until = open?.start ?: outFrames
        if (until <= emitted && done.isEmpty()) return null
        val n = until - emitted
        val take = n * k
        val posteriors = PhonemeEvidence.Posteriors(k, emitted, n,
            IntArray(take) { ids[it] }, DoubleArray(take) { probs[it] })
        ids.subList(0, take).clear()
        probs.subList(0, take).clear()
        val e = PhonemeEvidence(manifest.inventory, manifest.frameMs, done, posteriors)
        done = ArrayList()
        emitted = until
        return e
    }

    companion object {
        fun round4(x: Double) = Math.round(x * 1e4) / 1e4

        /** The [k] best of `row[from until from + n]`, best first, as (index, probability). */
        fun topK(row: FloatArray, from: Int, n: Int, k: Int): List<Pair<Int, Double>> {
            val bi = IntArray(k)
            val bv = FloatArray(k)
            var size = 0
            for (i in 0 until n) {
                val v = row[from + i]
                if (size < k || v > bv[size - 1]) {
                    var j = if (size < k) size else k - 1
                    if (size < k) size++
                    while (j > 0 && bv[j - 1] < v) { bi[j] = bi[j - 1]; bv[j] = bv[j - 1]; j-- }
                    bi[j] = i; bv[j] = v
                }
            }
            return (0 until size).map { bi[it] to exp(bv[it].toDouble()) }
        }
    }
}

package com.quranhub.app.recite

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * The Kotlin listener against Tilawa's own (`@tilawa/core` 1.0.0-rc.1, Node): fixtures in test/resources were made by
 * running its fbank and listener on the same WAV (the listener with a deterministic fake model, so the CTC decode,
 * top-k posteriors and chunking are compared exactly).
 */
class ListenerParityTest {
    private fun resource(name: String) = File(javaClass.classLoader!!.getResource(name)!!.toURI())

    private fun wav(name: String): FloatArray {
        val b = resource(name).readBytes()
        var pos = 12
        val buf = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        while (true) {
            val id = String(b, pos, 4)
            val size = buf.getInt(pos + 4)
            if (id == "data") {
                val out = FloatArray(size / 2)
                for (i in out.indices) out[i] = buf.getShort(pos + 8 + 2 * i) / 32768f
                return out
            }
            pos += 8 + size + (size and 1)
        }
    }

    @Test fun fbankMatchesTilawa() {
        val expected = JSONObject(resource("fbank_expected.json").readText()).getJSONArray("frames")
        val samples = wav("fbank_input.wav")
        val fb = Fbank()
        val frames = fb.push(samples.copyOfRange(0, 7000)) + fb.push(samples.copyOfRange(7000, samples.size))
        assertEquals(expected.length(), frames.size)
        var worst = 0.0
        frames.forEachIndexed { i, f ->
            val e = expected.getJSONArray(i)
            for (m in 0 until Fbank.MELS) worst = maxOf(worst, abs(f[m] - e.getDouble(m)))
        }
        assert(worst < 1e-4) { "max fbank difference $worst" }
    }

    @Test fun listenerDecodeMatchesTilawa() {
        val registry = JSONObject(File("src/main/assets/tilawa/models-v1.json").readText()).getJSONArray("tiers")
        val manifest = (0 until registry.length()).map { registry.getJSONObject(it) }.first { it.getString("tier") == "lite" }
            .let { ModelManifest.parse(it.getJSONObject("manifest")) }
        val vocab = manifest.tokens.length + 1
        var call = 0
        val fake = object : StreamingModel {
            override fun run(x: FloatArray, states: List<Any>): StreamingModel.Output {
                val lp = FloatArray(8 * vocab)
                for (t in 0 until 8) for (v in 0 until vocab) {
                    val h = ((call * 73856093L).toInt() xor (t * 19349663L).toInt() xor (v * 83492791L).toInt()) and 0x7fffffff
                    lp[t * vocab + v] = if (v == 0 && (t + call) % 3 != 0) 0f else (-(h % 1000) / 100.0).toFloat()
                }
                call++
                return StreamingModel.Output(lp, states)
            }
        }
        val listener = Listener(manifest, fake)
        val samples = wav("listener_input.wav")
        val got = JSONArray()
        var i = 0
        while (i < samples.size) {
            listener.push(samples.copyOfRange(i, minOf(i + 1600, samples.size)))?.let { got.put(JSONObject(it.toJson())) }
            i += 1600
        }
        listener.end()?.let { got.put(JSONObject(it.toJson())) }
        val expected = JSONArray(resource("listener_expected.json").readText())
        assertEquals(expected.length(), got.length())
        for (k in 0 until expected.length()) assertSame(expected.getJSONObject(k), got.getJSONObject(k), "chunk $k")
    }

    /** JSON equality with numbers compared as doubles (1 vs 1.0). */
    private fun assertSame(a: Any?, b: Any?, at: String) {
        when (a) {
            is JSONObject -> {
                b as JSONObject
                val keys = a.keys().asSequence().toSet()
                assertEquals(at, keys, b.keys().asSequence().toSet())
                keys.forEach { assertSame(a.get(it), b.get(it), "$at.$it") }
            }
            is JSONArray -> { b as JSONArray; assertEquals(at, a.length(), b.length()); for (i in 0 until a.length()) assertSame(a.get(i), b.get(i), "$at[$i]") }
            is Number -> assertEquals(at, a.toDouble(), (b as Number).toDouble(), 1e-9)
            else -> assertEquals(at, a, b)
        }
    }

    @Test fun layoutWordJoinsTheFourPairs() {
        assertEquals(3, WordRef(2, 181, 3).layoutWord)
        assertEquals(3, WordRef(2, 181, 4).layoutWord)
        assertEquals(13, WordRef(2, 181, 14).layoutWord)
        assertEquals(3, WordRef(37, 130, 4).layoutWord)
        assertEquals(5, WordRef(2, 182, 5).layoutWord)
    }
}

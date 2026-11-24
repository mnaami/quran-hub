package com.quranhub.app.recite

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Streaming 80-dim log-mel fbank at 16 kHz, a line-by-line port of Tilawa's `runtime/fbank.ts` (MIT), which matches
 * the model's training features: `torchaudio.compliance.kaldi.fbank(num_mel_bins=80, dither=0, energy_floor=1e-10,
 * high_freq=-400)`: 25 ms povey window, 10 ms shift, snip_edges, per-frame DC removal, pre-emphasis 0.97.
 */
class Fbank {
    private var pending = FloatArray(0)
    private val re = DoubleArray(NFFT)
    private val im = DoubleArray(NFFT)

    /** 16 kHz float samples in [-1, 1]; returns every newly complete frame. */
    fun push(samples: FloatArray): List<FloatArray> {
        val buf = FloatArray(pending.size + samples.size)
        pending.copyInto(buf)
        samples.copyInto(buf, pending.size)
        val out = ArrayList<FloatArray>()
        var off = 0
        while (off + WIN <= buf.size) {
            re.fill(0.0)
            im.fill(0.0)
            var mean = 0.0
            for (i in 0 until WIN) mean += buf[off + i]
            mean /= WIN
            for (i in WIN - 1 downTo 0) {
                val x = buf[off + i] - mean
                val prev = if (i > 0) buf[off + i - 1] - mean else x
                re[i] = (x - 0.97 * prev) * POVEY[i]
            }
            fft(re, im)
            val frame = FloatArray(MELS)
            for (m in 0 until MELS) {
                val start = MEL_START[m]
                val weights = MEL_WEIGHTS[m]
                var e = 0.0
                for (j in weights.indices) {
                    val k = start + j
                    e += weights[j] * (re[k] * re[k] + im[k] * im[k])
                }
                frame[m] = ln(max(e, EPS)).toFloat()
            }
            out += frame
            off += HOP
        }
        pending = buf.copyOfRange(off, buf.size)
        return out
    }

    companion object {
        const val SAMPLE_RATE = 16000
        const val MELS = 80
        private const val WIN = 400
        private const val HOP = 160
        private const val NFFT = 512
        private const val EPS = 1.1920928955078125e-7

        private fun mel(hz: Double) = 1127 * ln(1 + hz / 700)

        private val POVEY = DoubleArray(WIN) { i -> (0.5 - 0.5 * cos(2 * PI * i / (WIN - 1))).pow(0.85) }

        private val MEL_START: IntArray
        private val MEL_WEIGHTS: Array<DoubleArray>

        init {
            val lo = mel(20.0)
            val hi = mel(SAMPLE_RATE / 2.0 - 400)
            val step = (hi - lo) / (MELS + 1)
            val starts = IntArray(MELS)
            MEL_WEIGHTS = Array(MELS) { m ->
                val l = lo + m * step
                val c = lo + (m + 1) * step
                val r = lo + (m + 2) * step
                val bins = ArrayList<Int>()
                val weights = ArrayList<Double>()
                for (k in 0 until NFFT / 2) {
                    val f = mel(k.toDouble() * SAMPLE_RATE / NFFT)
                    val v = min((f - l) / (c - l), (r - f) / (r - c))
                    if (v > 0) { bins += k; weights += v }
                }
                starts[m] = bins.firstOrNull() ?: 0
                weights.toDoubleArray()
            }
            MEL_START = starts
        }

        private val COS = DoubleArray(NFFT / 2) { k -> cos(-2 * PI * k / NFFT) }
        private val SIN = DoubleArray(NFFT / 2) { k -> sin(-2 * PI * k / NFFT) }
        private val REVERSED = IntArray(NFFT) { i ->
            var r = 0
            var b = 1
            var x = i
            while (b < NFFT) { r = (r shl 1) or (x and 1); b = b shl 1; x = x shr 1 }
            r
        }

        private fun fft(re: DoubleArray, im: DoubleArray) {
            for (i in 0 until NFFT) {
                val j = REVERSED[i]
                if (i < j) {
                    var t = re[i]; re[i] = re[j]; re[j] = t
                    t = im[i]; im[i] = im[j]; im[j] = t
                }
            }
            var len = 2
            while (len <= NFFT) {
                val half = len shr 1
                val stride = NFFT / len
                var i = 0
                while (i < NFFT) {
                    for (k in 0 until half) {
                        val wr = COS[k * stride]
                        val wi = SIN[k * stride]
                        val a = i + k
                        val b = a + half
                        val xr = re[b] * wr - im[b] * wi
                        val xi = re[b] * wi + im[b] * wr
                        re[b] = re[a] - xr
                        im[b] = im[a] - xi
                        re[a] += xr
                        im[a] += xi
                    }
                    i += len
                }
                len = len shl 1
            }
        }
    }
}

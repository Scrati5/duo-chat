package com.scrat.plottwist.live

import kotlin.math.*

/** Turns speech into the picture of its sound that the mouth model reads: 80 bands, 80 steps a second. */
object Mel {
    const val RATE = 16000
    const val PER_SECOND = 80
    const val WINDOW = 16
    private const val N = 800
    private const val HOP = 200
    private const val BINS = N / 2 + 1
    private val cos = FloatArray(N) { cos(2 * PI * it / N).toFloat() }
    private val sin = FloatArray(N) { sin(2 * PI * it / N).toFloat() }
    private val hann = FloatArray(N) { (.5 - .5 * cos(2 * PI * it / N)).toFloat() }

    private fun toMel(f: Double) = if (f < 1000) f * 3 / 200 else 15 + ln(f / 1000) / (ln(6.4) / 27)
    private fun toHz(m: Double) = if (m < 15) m * 200 / 3 else 1000 * exp((ln(6.4) / 27) * (m - 15))
    private val bank: Array<FloatArray> = run {
        val lo = toMel(55.0); val hi = toMel(7600.0); val f = DoubleArray(82) { toHz(lo + (hi - lo) * it / 81) }
        Array(80) { b -> FloatArray(BINS) { k ->
            val x = k * RATE.toDouble() / N
            (max(0.0, min((x - f[b]) / (f[b + 1] - f[b]), (f[b + 2] - x) / (f[b + 2] - f[b + 1]))) * 2 / (f[b + 2] - f[b])).toFloat()
        } }
    }

    /** Bands first: result[band][step]. */
    fun of(pcm: FloatArray): Array<FloatArray> {
        val x = FloatArray(pcm.size) { if (it == 0) pcm[0] else pcm[it] - .97f * pcm[it - 1] }
        val steps = 1 + x.size / HOP; val out = Array(80) { FloatArray(steps) }; val w = FloatArray(N); val mag = FloatArray(BINS)
        for (t in 0 until steps) {
            val at = t * HOP - N / 2
            for (i in 0 until N) { val j = at + i; w[i] = if (j in x.indices) x[j] * hann[i] else 0f }
            for (k in 0 until BINS) {
                var re = 0f; var im = 0f; var p = 0
                for (i in 0 until N) { re += w[i] * cos[p]; im -= w[i] * sin[p]; p += k; if (p >= N) p -= N }
                mag[k] = sqrt(re * re + im * im)
            }
            for (b in 0 until 80) {
                var s = 0f; val f = bank[b]; for (k in 0 until BINS) s += f[k] * mag[k]
                out[b][t] = (8 * ((20 * log10(max(1e-5f, s)) - 20 + 100) / 100) - 4).coerceIn(-4f, 4f)
            }
        }
        return out
    }

    /** Changes the sample rate with a windowed sinc, so that no hiss folds back into the voice. */
    fun resample(x: FloatArray, from: Int, to: Int): FloatArray {
        if (from == to) return x
        val step = from.toDouble() / to; val cut = min(1.0, 1 / step) * .95; val half = ceil(12 / cut).toInt()
        return FloatArray((x.size / step).toInt()) { i ->
            val c = i * step; val m = floor(c).toInt(); var s = 0.0
            for (j in max(0, m - half)..min(x.size - 1, m + half)) {
                val d = c - j; val a = PI * d * cut
                s += x[j] * cut * (if (abs(a) < 1e-9) 1.0 else sin(a) / a) * (.5 + .5 * cos(PI * (d / (half + 1))))
            }
            s.toFloat()
        }
    }
}

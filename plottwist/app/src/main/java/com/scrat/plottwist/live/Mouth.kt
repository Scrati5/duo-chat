package com.scrat.plottwist.live

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.*
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.exp

/** Redraws an actor's mouth so that it forms the words being spoken. */
class Mouth(model: File) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val run = env.createSession(model.path, OrtSession.SessionOptions().apply { setIntraOpNumThreads(4); setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT) })
    private val px = IntArray(S * S); private val x = FloatBuffer.allocate(6 * S * S); private val m = FloatBuffer.allocate(80 * Mel.WINDOW)
    private val crop = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888); private val pen = Canvas(crop); private val soft = Paint(Paint.FILTER_BITMAP_FLAG)

    /** A see-through patch to lay over [box] of [frame], for the sound that starts at [step]. [open] shows the same face in the middle of a word, for its lips and teeth. */
    @Synchronized fun patch(frame: Bitmap, box: Rect, mel: Array<FloatArray>, step: Int, open: IntArray): Bitmap {
        pen.drawBitmap(frame, box, Rect(0, 0, S, S), soft); crop.getPixels(px, 0, S, 0, 0, S, S)
        val n = S * S
        for (i in 0 until n) {
            val p = px[i]; val b = (p and 255) / 255f; val g = (p shr 8 and 255) / 255f; val r = (p shr 16 and 255) / 255f; val top = i < n / 2
            x.put(i, if (top) b else 0f); x.put(n + i, if (top) g else 0f); x.put(2 * n + i, if (top) r else 0f)
            val q = open[i]; x.put(3 * n + i, (q and 255) / 255f); x.put(4 * n + i, (q shr 8 and 255) / 255f); x.put(5 * n + i, (q shr 16 and 255) / 255f)
        }
        val last = mel[0].size - 1
        for (b in 0 until 80) for (t in 0 until Mel.WINDOW) m.put(b * Mel.WINDOW + t, mel[b][(step + t).coerceIn(0, last)])
        x.rewind(); m.rewind()
        OnnxTensor.createTensor(env, m, longArrayOf(1, 1, 80, Mel.WINDOW.toLong())).use { a -> OnnxTensor.createTensor(env, x, longArrayOf(1, 6, S.toLong(), S.toLong())).use { v ->
            run.run(mapOf("mel_spectrogram" to a, "video_frames" to v)).use { r ->
                val o = (r[0] as OnnxTensor).floatBuffer
                fun c(k: Int, i: Int) = (o.get(k * n + i) * 255f + .5f).toInt().coerceIn(0, 255)
                for (i in 0 until n) px[i] = if (mask[i] == 0) 0 else (mask[i] shl 24) or (c(2, i) shl 16) or (c(1, i) shl 8) or c(0, i)
            }
        } }
        return Bitmap.createBitmap(px, S, S, Bitmap.Config.ARGB_8888)
    }

    override fun close() { run.close(); crop.recycle() }

    companion object {
        const val S = 256
        /** A soft oval over the mouth and chin, the same one that the filmed lines use. */
        private val mask: IntArray = run {
            val a = FloatArray(S * S) { i -> val dx = (i % S - 128) / 58f; val dy = (i / S - 196) / 46f; if (dx * dx + dy * dy <= 1f) 1f else 0f }
            val k = FloatArray(67) { val d = it - 33f; exp(-d * d / (2 * 11f * 11f)) }; val sum = k.sum(); val b = FloatArray(S * S)
            for (y in 0 until S) for (x in 0 until S) { var s = 0f; for (j in k.indices) s += k[j] * a[y * S + (x + j - 33).coerceIn(0, S - 1)]; b[y * S + x] = s / sum }
            IntArray(S * S) { i -> val x = i % S; val y = i / S; var s = 0f; for (j in k.indices) s += k[j] * b[(y + j - 33).coerceIn(0, S - 1) * S + x]; (s / sum * 255 + .5f).toInt() }
        }
    }
}

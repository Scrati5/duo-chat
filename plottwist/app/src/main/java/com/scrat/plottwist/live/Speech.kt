package com.scrat.plottwist.live

import com.k2fsa.sherpa.onnx.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Speaks new lines in an actor's own voice, on the phone. Blocking, call from a background thread. */
class Speech(dir: File) : AutoCloseable {
    private fun f(n: String) = "/$n"
    private val tts = dir.path.let { d ->
        OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(
            pocket = OfflineTtsPocketModelConfig(lmFlow = d + f("lm_flow.int8.onnx"), lmMain = d + f("lm_main.int8.onnx"), encoder = d + f("encoder.onnx"), decoder = d + f("decoder.int8.onnx"),
                textConditioner = d + f("text_conditioner.onnx"), vocabJson = d + f("vocab.json"), tokenScoresJson = d + f("token_scores.json")), numThreads = 4)))
    }

    class Voice(val pcm: FloatArray, val rate: Int)

    /** Returns sound at 24 kHz. */
    @Synchronized fun say(text: String, like: Voice): Voice {
        val a = tts.generateWithConfig(text, GenerationConfig(referenceAudio = like.pcm, referenceSampleRate = like.rate, numSteps = 5))
        val s = a.samples; val top = s.maxOfOrNull { kotlin.math.abs(it) } ?: 0f; val g = if (top > .01f) .89f / top else 1f
        return Voice(FloatArray(s.size) { s[it] * g }, a.sampleRate)
    }

    override fun close() = tts.release()

    companion object {
        fun write(v: Voice, f: File) {
            val b = ByteBuffer.allocate(44 + v.pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN); val n = v.pcm.size * 2
            b.put("RIFF".toByteArray()).putInt(36 + n).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(v.rate).putInt(v.rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(n)
            for (x in v.pcm) b.putShort((x * 32767).toInt().coerceIn(-32768, 32767).toShort()); f.writeBytes(b.array())
        }

        /** Reads a plain 16-bit mono WAV. */
        fun read(f: File): Voice {
            val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN); var at = 12; var rate = 24000
            while (at + 8 <= b.limit()) {
                val id = b.getInt(at); val len = b.getInt(at + 4)
                if (id == 0x20746d66) rate = b.getInt(at + 12)
                if (id == 0x61746164) { val n = minOf(len, b.limit() - at - 8) / 2; return Voice(FloatArray(n) { b.getShort(at + 8 + it * 2) / 32768f }, rate) }
                at += 8 + len + (len and 1)
            }
            throw java.io.IOException("not a WAV file")
        }
    }
}

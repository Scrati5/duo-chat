package com.scrat.plottwist.ai

import java.nio.ByteBuffer
import java.nio.ByteOrder

object Wav {
    /** Gemini returns either a WAV file or bare 24 kHz mono 16-bit samples. Players need the header. */
    fun ensure(b: ByteArray, rate: Int = 24000): ByteArray {
        if (b.size > 12 && String(b, 0, 4, Charsets.US_ASCII) == "RIFF") return b
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + b.size).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(b.size)
        return h.array() + b
    }
}

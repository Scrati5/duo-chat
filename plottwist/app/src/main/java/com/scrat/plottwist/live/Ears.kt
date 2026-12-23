package com.scrat.plottwist.live

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/** Listens to the viewer with the phone's own speech recognition. Main thread only. */
class Ears(private val ctx: Context) : AutoCloseable {
    private var r: SpeechRecognizer? = null
    val able get() = SpeechRecognizer.isRecognitionAvailable(ctx)

    fun listen(partial: (String) -> Unit, done: (String?) -> Unit) {
        close()
        val onPhone = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
        start(onPhone, partial, done)
    }

    private fun start(onPhone: Boolean, partial: (String) -> Unit, done: (String?) -> Unit) {
        val s = if (onPhone && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) else SpeechRecognizer.createSpeechRecognizer(ctx)
        r = s; var heard = ""
        s.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(b: Bundle) { first(b)?.let { heard = it; partial(it) } }
            override fun onResults(b: Bundle) { val t = first(b) ?: heard; close(); done(t.ifBlank { null }) }
            override fun onError(e: Int) {
                Log.i("PTTEST", "ears error $e onPhone=$onPhone"); close()
                // A phone can offer offline listening without having the language yet.
                if (onPhone && heard.isBlank() && (e == 12 || e == 13)) start(false, partial, done) else done(heard.ifBlank { null })
            }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        s.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US"))
    }

    fun finish() { r?.stopListening() }
    private fun first(b: Bundle) = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
    override fun close() { r?.destroy(); r = null }
}

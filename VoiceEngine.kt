package com.jarvis.personalassistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Speech-to-text (Android SpeechRecognizer) and text-to-speech (Android TextToSpeech). Both free. */
class VoiceEngine(
    private val context: Context,
    private val listener: Listener
) {

    interface Listener {
        fun onListening()
        fun onPartial(text: String)
        fun onResult(text: String)
        fun onError(message: String)
        fun onSpeakingDone()
    }

    private val main = Handler(Looper.getMainLooper())
    private var ttsReady = false
    private var ttsFailed = false
    private var pendingText: String? = null
    private var recognizer: SpeechRecognizer? = null

    private var tts: TextToSpeech? = TextToSpeech(context) { status ->
        if (status == TextToSpeech.SUCCESS) {
            onTtsReady()
        } else {
            ttsFailed = true
            if (pendingText != null) {
                pendingText = null
                listener.onSpeakingDone()
            }
        }
    }

    private fun onTtsReady() {
        val engine = tts ?: return
        val result = engine.setLanguage(Locale.getDefault())
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}

            override fun onDone(utteranceId: String?) {
                main.post { listener.onSpeakingDone() }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                main.post { listener.onSpeakingDone() }
            }
        })
        ttsReady = true
        val waiting = pendingText
        if (waiting != null) {
            pendingText = null
            speak(waiting)
        }
    }

    fun speak(text: String) {
        val engine = tts ?: return
        if (ttsFailed) {
            listener.onSpeakingDone()
            return
        }
        if (!ttsReady) {
            pendingText = text
            return
        }
        val clipped = if (text.length > 3500) text.substring(0, 3500) else text
        engine.speak(clipped, TextToSpeech.QUEUE_FLUSH, null, "jarvis-utterance")
    }

    fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.onError("Speech recognition is not available on this phone.")
            return
        }
        tts?.stop()
        destroyRecognizer()

        val sr = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                listener.onListening()
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onError(error: Int) {
                val message = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't catch that. Tap and try again."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing."
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech service needs internet or an offline language pack."
                    else -> "Speech error ($error). Try again."
                }
                destroyRecognizer()
                listener.onError(message)
            }

            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                destroyRecognizer()
                if (text.isNullOrBlank()) {
                    listener.onError("I didn't catch that. Tap and try again.")
                } else {
                    listener.onResult(text)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                if (!text.isNullOrBlank()) listener.onPartial(text)
            }
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        }
        sr.startListening(intent)
    }

    private fun destroyRecognizer() {
        recognizer?.destroy()
        recognizer = null
    }

    fun shutdown() {
        destroyRecognizer()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}

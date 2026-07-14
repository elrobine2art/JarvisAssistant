package com.jarvis.assistant.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** Mirrors the mic button's visual state in the UI. */
enum class ListeningState {
    IDLE,
    LISTENING,
    PROCESSING,
    ERROR
}

/**
 * Thin wrapper around the platform [SpeechRecognizer].
 *
 * Exposes:
 *  - [state] — a StateFlow the UI observes to animate the mic button
 *  - [transcript] — a SharedFlow that emits one final recognized utterance per event
 *
 * Call [startListening] from a button tap. By default the recognizer stops after one
 * utterance (Android's built-in silence detection ends the session); [continuousMode]
 * automatically restarts listening after every result so the user doesn't have to keep
 * tapping the mic — closer to a real "always listening" assistant.
 */
class SpeechRecognitionManager(
    private val context: Context,
    private var continuousMode: Boolean = false
) {
    private val tag = "SpeechRecognitionMgr"

    private var recognizer: SpeechRecognizer? = null

    private val _state = MutableStateFlow(ListeningState.IDLE)
    val state: StateFlow<ListeningState> = _state.asStateFlow()

    private val _transcript = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val transcript: SharedFlow<String> = _transcript.asSharedFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    fun setContinuousMode(enabled: Boolean) {
        continuousMode = enabled
    }

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening() {
        if (!isAvailable()) {
            Log.e(tag, "Speech recognition not available on this device")
            _state.value = ListeningState.ERROR
            return
        }

        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).also {
                it.setRecognitionListener(listener)
            }
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200)
        }

        _state.value = ListeningState.LISTENING
        recognizer?.startListening(intent)
    }

    fun stopListening() {
        recognizer?.stopListening()
        _state.value = ListeningState.IDLE
    }

    fun destroy() {
        recognizer?.destroy()
        recognizer = null
        _state.value = ListeningState.IDLE
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _state.value = ListeningState.LISTENING
        }

        override fun onBeginningOfSpeech() {
            _state.value = ListeningState.LISTENING
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Hook point for a live waveform / amplitude visualizer if desired later.
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _state.value = ListeningState.PROCESSING
        }

        override fun onError(error: Int) {
            Log.w(tag, "Speech recognizer error code: $error")
            _state.value = ListeningState.ERROR
            _partialTranscript.value = ""
            if (continuousMode) {
                // Restart on recoverable errors (e.g. ERROR_NO_MATCH / ERROR_SPEECH_TIMEOUT)
                // so "always on" mode keeps listening instead of silently dying.
                startListening()
            } else {
                _state.value = ListeningState.IDLE
            }
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()
            _partialTranscript.value = ""
            if (!best.isNullOrBlank()) {
                _transcript.tryEmit(best)
            }
            _state.value = ListeningState.IDLE
            if (continuousMode) {
                startListening()
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            matches?.firstOrNull()?.let { _partialTranscript.value = it }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}

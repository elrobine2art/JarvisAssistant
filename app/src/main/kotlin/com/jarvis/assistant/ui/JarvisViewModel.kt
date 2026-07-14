package com.jarvis.assistant.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.intentengine.Command
import com.jarvis.assistant.intentengine.CommandExecutor
import com.jarvis.assistant.intentengine.CommandParser
import com.jarvis.assistant.speech.ListeningState
import com.jarvis.assistant.speech.SpeechRecognitionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** One line of the on-screen "terminal" log. */
data class TranscriptEntry(
    val id: Long,
    val speechCaptured: String,
    val intentParsed: String,
    val actionExecuted: String,
    val success: Boolean
)

/** Coarse app-level state, independent of the raw [ListeningState] from the recognizer. */
enum class JarvisState { IDLE, LISTENING, PROCESSING, EXECUTING }

data class JarvisUiState(
    val jarvisState: JarvisState = JarvisState.IDLE,
    val partialTranscript: String = "",
    val log: List<TranscriptEntry> = emptyList(),
    val accessibilityServiceEnabled: Boolean = false,
    val micAvailable: Boolean = true
)

class JarvisViewModel(application: Application) : AndroidViewModel(application) {

    private val speechManager = SpeechRecognitionManager(application, continuousMode = false)
    private val commandExecutor = CommandExecutor(application.applicationContext)

    private val _uiState = MutableStateFlow(JarvisUiState())
    val uiState: StateFlow<JarvisUiState> = _uiState.asStateFlow()

    private var nextLogId = 0L

    init {
        viewModelScope.launch {
            speechManager.state.collect { listeningState ->
                val mapped = when (listeningState) {
                    ListeningState.IDLE -> JarvisState.IDLE
                    ListeningState.LISTENING -> JarvisState.LISTENING
                    ListeningState.PROCESSING -> JarvisState.PROCESSING
                    ListeningState.ERROR -> JarvisState.IDLE
                }
                _uiState.value = _uiState.value.copy(jarvisState = mapped)
            }
        }

        viewModelScope.launch {
            speechManager.partialTranscript.collect { partial ->
                _uiState.value = _uiState.value.copy(partialTranscript = partial)
            }
        }

        viewModelScope.launch {
            speechManager.transcript.collect { spokenText ->
                handleSpokenText(spokenText)
            }
        }

        _uiState.value = _uiState.value.copy(micAvailable = speechManager.isAvailable())
    }

    fun onMicTapped() {
        val current = _uiState.value.jarvisState
        if (current == JarvisState.LISTENING) {
            speechManager.stopListening()
        } else {
            speechManager.startListening()
        }
    }

    /** Called from the UI (e.g. onResume) to reflect whether the user has enabled the service. */
    fun refreshAccessibilityStatus() {
        _uiState.value = _uiState.value.copy(
            accessibilityServiceEnabled = JarvisAccessibilityService.isRunning()
        )
    }

    private fun handleSpokenText(spokenText: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(jarvisState = JarvisState.PROCESSING)

            val command = CommandParser.parse(spokenText)
            val intentDescription = describeCommand(command)

            _uiState.value = _uiState.value.copy(jarvisState = JarvisState.EXECUTING)

            val result = commandExecutor.execute(command)

            appendLog(
                speechCaptured = spokenText,
                intentParsed = intentDescription,
                actionExecuted = result.message,
                success = result.success
            )

            _uiState.value = _uiState.value.copy(jarvisState = JarvisState.IDLE)
        }
    }

    private fun describeCommand(command: Command): String = when (command) {
        is Command.OpenApp -> "OpenApp(\"${command.appName}\")"
        is Command.ClickElement -> "ClickElement(\"${command.label}\")"
        is Command.TapCoordinates -> "TapCoordinates(${command.x}, ${command.y})"
        Command.GoBack -> "GoBack"
        Command.GoHome -> "GoHome"
        is Command.NeedsDeepReasoning -> "NeedsDeepReasoning(\"${command.rawText}\")"
        is Command.Unknown -> "Unknown"
    }

    private fun appendLog(
        speechCaptured: String,
        intentParsed: String,
        actionExecuted: String,
        success: Boolean
    ) {
        val entry = TranscriptEntry(
            id = nextLogId++,
            speechCaptured = speechCaptured,
            intentParsed = intentParsed,
            actionExecuted = actionExecuted,
            success = success
        )
        _uiState.value = _uiState.value.copy(log = _uiState.value.log + entry)
    }

    override fun onCleared() {
        super.onCleared()
        speechManager.destroy()
    }
}

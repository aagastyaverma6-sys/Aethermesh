package com.example.ai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

enum class VoicePhase(val label: String) {
    IDLE("Ready"),
    LISTENING("Listening"),
    THINKING("Generating"),
    SPEAKING("Speaking")
}

@Immutable
data class OfflineVoiceUiState(
    val phase: VoicePhase = VoicePhase.IDLE,
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val handsFreeEnabled: Boolean = false,
    val voiceOutputMuted: Boolean = false,
    val ttsReady: Boolean = false,
    val offlineSttAvailable: Boolean = true,
    val notice: String? = null
)

class OfflineVoiceEngine(
    private val context: Context,
    private val onFinalTranscript: (String) -> Unit
) {
    private val _state = MutableStateFlow(
        OfflineVoiceUiState(
            offlineSttAvailable = checkOfflineSttAvailable()
        )
    )
    val state: StateFlow<OfflineVoiceUiState> = _state.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var currentSpeechRate: Float = 1.0f

    init {
        initTts()
    }

    fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkOfflineSttAvailable(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        } else {
            SpeechRecognizer.isRecognitionAvailable(context)
        }
    }

    private fun initTts() {
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts ?: return@TextToSpeech
                    engine.language = Locale.getDefault()
                    val offlineVoice = runCatching {
                        engine.voices?.firstOrNull { voice ->
                            !voice.isNetworkConnectionRequired &&
                                voice.locale.language == Locale.getDefault().language
                        }
                    }.getOrNull()
                    if (offlineVoice != null) {
                        engine.voice = offlineVoice
                    }
                    engine.setSpeechRate(currentSpeechRate)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _state.update { it.copy(phase = VoicePhase.SPEAKING) }
                        }

                        override fun onDone(utteranceId: String?) {
                            onTtsCompleted()
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            onTtsCompleted()
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            onTtsCompleted()
                        }
                    })
                    _state.update { it.copy(ttsReady = true) }
                }
            }
        }
    }

    private fun onTtsCompleted() {
        val resumeListening = _state.value.handsFreeEnabled && hasMicPermission()
        _state.update { it.copy(phase = VoicePhase.IDLE) }
        if (resumeListening) {
            startListening()
        }
    }

    fun setHandsFree(enabled: Boolean) {
        _state.update { it.copy(handsFreeEnabled = enabled, notice = null) }
        if (enabled && _state.value.phase == VoicePhase.IDLE && hasMicPermission()) {
            startListening()
        } else if (!enabled && _state.value.phase == VoicePhase.LISTENING) {
            stopListening()
        }
    }

    fun setVoiceMuted(muted: Boolean) {
        _state.update { it.copy(voiceOutputMuted = muted) }
        if (muted) {
            stopSpeaking()
        }
    }

    fun setSpeechRate(rate: Float) {
        currentSpeechRate = rate.coerceIn(0.6f, 1.8f)
        runCatching { tts?.setSpeechRate(currentSpeechRate) }
    }

    fun markThinking() {
        _state.update { it.copy(phase = VoicePhase.THINKING, partialTranscript = "", rmsLevel = 0f) }
    }

    fun markIdle() {
        if (_state.value.phase != VoicePhase.SPEAKING) {
            _state.update { it.copy(phase = VoicePhase.IDLE, partialTranscript = "", rmsLevel = 0f) }
        }
    }

    fun speakIfEnabled(text: String) {
        if (_state.value.voiceOutputMuted || text.isBlank()) {
            onTtsCompleted()
            return
        }
        val engine = tts
        if (engine == null || !_state.value.ttsReady) {
            onTtsCompleted()
            return
        }
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "aether_reply")
        }
        _state.update { it.copy(phase = VoicePhase.SPEAKING) }
        val result = runCatching {
            engine.speak(text.take(900), TextToSpeech.QUEUE_FLUSH, params, "aether_reply")
        }.getOrDefault(TextToSpeech.ERROR)
        if (result != TextToSpeech.SUCCESS) {
            onTtsCompleted()
        }
    }

    fun stopSpeaking() {
        runCatching { tts?.stop() }
        if (_state.value.phase == VoicePhase.SPEAKING) {
            _state.update { it.copy(phase = VoicePhase.IDLE) }
        }
    }

    fun toggleListening() {
        when (_state.value.phase) {
            VoicePhase.LISTENING -> stopListening()
            VoicePhase.SPEAKING -> {
                stopSpeaking()
                startListening()
            }
            VoicePhase.IDLE, VoicePhase.THINKING -> startListening()
        }
    }

    fun startListening() {
        if (!hasMicPermission()) {
            _state.update {
                it.copy(
                    phase = VoicePhase.IDLE,
                    notice = "Microphone access is needed for voice input."
                )
            }
            return
        }

        stopSpeaking()
        destroyRecognizer()

        val offlineOnlyAvailable = checkOfflineSttAvailable()
        val recognizer = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        } catch (_: Exception) {
            null
        }

        if (recognizer == null) {
            _state.update {
                it.copy(
                    phase = VoicePhase.IDLE,
                    offlineSttAvailable = false,
                    notice = "Offline speech recognition is not installed on this device. You can type below or install an on-device voice pack in Android Settings."
                )
            }
            return
        }

        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _state.update {
                    it.copy(
                        phase = VoicePhase.LISTENING,
                        partialTranscript = "",
                        rmsLevel = 0f,
                        offlineSttAvailable = offlineOnlyAvailable,
                        notice = null
                    )
                }
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                _state.update { it.copy(rmsLevel = normalized) }
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                _state.update { it.copy(rmsLevel = 0f) }
            }

            override fun onError(error: Int) {
                val message = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                        "No offline speech pack found for this language. Install an on-device speech pack in Android Settings or type your message."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        "Microphone permission is required for voice input."
                    else -> "Voice input stopped (code $error). Try again or type below."
                }
                val shouldRetryVad = _state.value.handsFreeEnabled &&
                    (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                _state.update {
                    it.copy(
                        phase = VoicePhase.IDLE,
                        rmsLevel = 0f,
                        notice = message
                    )
                }
                if (shouldRetryVad) {
                    startListening()
                }
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val transcript = matches.firstOrNull()?.trim().orEmpty()
                _state.update { it.copy(partialTranscript = "", rmsLevel = 0f) }
                if (transcript.isNotEmpty()) {
                    _state.update { it.copy(phase = VoicePhase.THINKING) }
                    onFinalTranscript(transcript)
                } else {
                    _state.update { it.copy(phase = VoicePhase.IDLE) }
                    if (_state.value.handsFreeEnabled) startListening()
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _state.update { it.copy(partialTranscript = partial) }
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
        }

        _state.update { it.copy(phase = VoicePhase.LISTENING, notice = null) }
        runCatching { recognizer.startListening(intent) }.onFailure {
            _state.update {
                it.copy(
                    phase = VoicePhase.IDLE,
                    notice = "Unable to start local microphone recognition on this device."
                )
            }
        }
    }

    fun stopListening() {
        runCatching { speechRecognizer?.stopListening() }
        if (_state.value.phase == VoicePhase.LISTENING) {
            _state.update { it.copy(phase = VoicePhase.IDLE, rmsLevel = 0f) }
        }
    }

    fun clearNotice() {
        _state.update { it.copy(notice = null) }
    }

    private fun destroyRecognizer() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    fun release() {
        destroyRecognizer()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }
}

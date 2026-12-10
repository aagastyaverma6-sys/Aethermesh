package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AetherDatabase
import com.example.ai.ChatHistoryRepository
import com.example.ai.OfflineAiEngine
import com.example.ai.OfflineVoiceEngine
import com.example.audio.AcousticFskModem
import com.example.audio.AcousticModemState
import com.example.mesh.LogSeverity
import com.example.mesh.MeshCoordinator
import com.example.mesh.PinCategory
import com.example.transport.BleMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AetherViewModel(application: Application) : AndroidViewModel(application) {

    private val meshCoordinator = MeshCoordinator(application, viewModelScope)
    val meshState: StateFlow<MeshCommandUiState> = meshCoordinator.state

    private val acousticModem = AcousticFskModem(viewModelScope)
    val acousticState: StateFlow<AcousticModemState> = acousticModem.state

    private val chatRepo = ChatHistoryRepository(AetherDatabase.getInstance(application).chatDao())
    private val aiEngine = OfflineAiEngine(application)
    private val voiceEngine = OfflineVoiceEngine(application) { transcript ->
        sendChatMessage(transcript, viaVoice = true)
    }

    private val _chatInternal = MutableStateFlow(AssistantUiState())
    val chatState: StateFlow<AssistantUiState> = _chatInternal.asStateFlow()

    private var generationJob: Job? = null

    init {
        viewModelScope.launch {
            combine(chatRepo.messages, voiceEngine.state) { messages, voice ->
                messages to voice
            }.collect { (messages, voice) ->
                _chatInternal.update {
                    it.copy(messages = messages, voiceState = voice)
                }
            }
        }
        refreshLocalModels()
    }

    fun refreshLocalModels() {
        viewModelScope.launch {
            val models = withContext(Dispatchers.IO) { aiEngine.listAvailableModels() }
            _chatInternal.update { state ->
                val currentId = state.modelConfig.selectedModelId
                val validId = when {
                    models.any { it.id == currentId } -> currentId
                    models.isNotEmpty() -> models.first().id
                    else -> ""
                }
                state.copy(
                    availableModels = models,
                    modelConfig = state.modelConfig.copy(selectedModelId = validId)
                )
            }
        }
    }

    fun sendChatMessage(prompt: String, viaVoice: Boolean = false) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isEmpty()) return

        val currentState = _chatInternal.value
        val config = currentState.modelConfig
        val selectedModel = currentState.availableModels.firstOrNull { it.id == config.selectedModelId }
        if (selectedModel == null) {
            voiceEngine.markIdle()
            _chatInternal.update {
                it.copy(errorMessage = "No .gguf model loaded. Import a .gguf file stored on your device.")
            }
            return
        }

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            val activeModelLabel = selectedModel.displayName

            chatRepo.saveMessage(
                role = "user",
                content = cleanPrompt,
                modelLabel = activeModelLabel,
                viaVoice = viaVoice
            )

            voiceEngine.markThinking()
            _chatInternal.update {
                it.copy(isGenerating = true, streamingText = "", errorMessage = null)
            }

            val buffer = StringBuilder()
            try {
                aiEngine.streamReply(
                    prompt = cleanPrompt,
                    history = currentState.messages,
                    config = config
                ).collect { chunk ->
                    buffer.append(chunk)
                    _chatInternal.update { it.copy(streamingText = buffer.toString()) }
                }

                val finalText = buffer.toString().trim()
                if (finalText.isNotEmpty()) {
                    chatRepo.saveMessage(
                        role = "assistant",
                        content = finalText,
                        modelLabel = activeModelLabel,
                        viaVoice = false
                    )
                    _chatInternal.update { it.copy(isGenerating = false, streamingText = "") }
                    voiceEngine.speakIfEnabled(finalText)
                } else {
                    _chatInternal.update {
                        it.copy(
                            isGenerating = false,
                            streamingText = "",
                            errorMessage = "Model produced an empty output."
                        )
                    }
                    voiceEngine.markIdle()
                }
            } catch (e: CancellationException) {
                voiceEngine.markIdle()
                _chatInternal.update { it.copy(isGenerating = false, streamingText = "") }
                throw e
            } catch (e: Exception) {
                voiceEngine.markIdle()
                _chatInternal.update {
                    it.copy(
                        isGenerating = false,
                        streamingText = "",
                        errorMessage = e.localizedMessage ?: "Failed to run local model."
                    )
                }
            }
        }
    }

    fun stopGeneration() {
        generationJob?.cancel()
        voiceEngine.markIdle()
        _chatInternal.update { it.copy(isGenerating = false, streamingText = "") }
    }

    fun selectModel(modelId: String) {
        _chatInternal.update {
            it.copy(
                modelConfig = it.modelConfig.copy(selectedModelId = modelId),
                errorMessage = null
            )
        }
        refreshLocalModels()
    }

    fun importLocalModel(uri: Uri) {
        viewModelScope.launch {
            _chatInternal.update { it.copy(isImportingModel = true, errorMessage = null) }
            val result = aiEngine.importModelFromUri(uri)
            result.onSuccess { added ->
                _chatInternal.update {
                    it.copy(
                        isImportingModel = false,
                        modelConfig = it.modelConfig.copy(selectedModelId = added.id),
                        errorMessage = null
                    )
                }
                refreshLocalModels()
            }.onFailure { err ->
                _chatInternal.update {
                    it.copy(
                        isImportingModel = false,
                        errorMessage = err.localizedMessage ?: "Could not import GGUF file."
                    )
                }
            }
        }
    }

    fun deleteLocalModel(modelId: String) {
        viewModelScope.launch {
            aiEngine.deleteImportedModel(modelId)
            refreshLocalModels()
        }
    }

    fun updateModelConfig(
        temperature: Float? = null,
        contextLength: Int? = null,
        speechRate: Float? = null,
        threads: Int? = null
    ) {
        if (speechRate != null) {
            voiceEngine.setSpeechRate(speechRate)
        }
        _chatInternal.update { state ->
            val current = state.modelConfig
            state.copy(
                modelConfig = current.copy(
                    temperature = temperature ?: current.temperature,
                    contextLength = contextLength ?: current.contextLength,
                    speechRate = speechRate ?: current.speechRate,
                    threads = threads ?: current.threads
                )
            )
        }
    }

    fun clearChatHistory() {
        generationJob?.cancel()
        voiceEngine.stopSpeaking()
        voiceEngine.markIdle()
        viewModelScope.launch {
            chatRepo.clearHistory()
            _chatInternal.update {
                it.copy(streamingText = "", isGenerating = false, errorMessage = null)
            }
        }
    }

    fun toggleVoiceMic() = voiceEngine.toggleListening()
    fun setHandsFree(enabled: Boolean) = voiceEngine.setHandsFree(enabled)
    fun setVoiceMuted(muted: Boolean) = voiceEngine.setVoiceMuted(muted)
    fun stopVoiceSpeaking() = voiceEngine.stopSpeaking()
    fun clearVoiceNotice() = voiceEngine.clearNotice()
    fun clearChatError() = _chatInternal.update { it.copy(errorMessage = null) }

    fun getRequiredRadioPermissions(): Array<String> = meshCoordinator.getRequiredRadioPermissions()
    fun onRadioPermissionsResult() = meshCoordinator.onRadioPermissionsResult()
    fun setBleMode(mode: BleMode) = meshCoordinator.setBleMode(mode)
    fun toggleNormalBle() = meshCoordinator.toggleNormalBle()
    fun toggleLongRangeBle(enabled: Boolean? = null) = meshCoordinator.toggleLongRangeBle(enabled)
    fun toggleBtClassic(enabled: Boolean? = null) = meshCoordinator.toggleBtClassic(enabled)
    fun toggleWifiDirect(enabled: Boolean? = null) = meshCoordinator.toggleWifiDirect(enabled)
    fun createWifiDirectGroup() = meshCoordinator.createWifiDirectGroup()
    fun connectWifiDirectPeer(deviceAddress: String) = meshCoordinator.connectWifiDirectPeer(deviceAddress)
    fun rescanPeers() = meshCoordinator.rescanPeers()
    fun onNodeDrag(nodeId: String, newXKm: Float, newYKm: Float) = meshCoordinator.onNodeDrag(nodeId, newXKm, newYKm)
    fun updateLinkRange(rangeKm: Float) = meshCoordinator.updateLinkRange(rangeKm)
    fun selectNode(nodeId: String?) = meshCoordinator.selectNode(nodeId)
    fun toggleNodeOnline(nodeId: String) = meshCoordinator.toggleNodeOnline(nodeId)
    fun toggleDisasterBlackout() = meshCoordinator.toggleDisasterBlackout()
    fun sendP2pMessage(text: String) = meshCoordinator.sendP2pMessage(text)
    fun broadcastSosPacket() = meshCoordinator.broadcastSosPacket()
    fun armPinCategory(category: PinCategory?) = meshCoordinator.armPinCategory(category)
    fun dropPinAt(xKm: Float, yKm: Float, categoryOverride: PinCategory? = null) =
        meshCoordinator.dropPinAt(xKm, yKm, categoryOverride)
    fun clearPins() = meshCoordinator.clearPins()
    fun toggleSimulateWrongKey() = meshCoordinator.toggleSimulateWrongKey()
    fun toggleBatterySaver() = meshCoordinator.toggleBatterySaver()

    fun updateAcousticMessage(msg: String) = acousticModem.updateMessage(msg)
    fun setAcousticHighBand(highBand: Boolean) = acousticModem.setHighBandMode(highBand)

    fun transmitAudioPulse() {
        val msg = acousticState.value.message.trim()
        if (msg.isEmpty()) return
        val modeLabel = if (acousticState.value.isHighBandUltrasonic) "6.8/8.2 kHz" else "1.2/2.2 kHz"
        meshCoordinator.appendLog("AUDIO", "Playing FSK tone ($modeLabel): $msg", LogSeverity.INFO)
        acousticModem.transmitPulse {
            meshCoordinator.appendLog("AUDIO", "Audio signal finished.", LogSeverity.SUCCESS)
        }
    }

    fun stopAudioPulse() {
        acousticModem.stop()
        meshCoordinator.appendLog("AUDIO", "Audio signal stopped.", LogSeverity.INFO)
    }

    override fun onCleared() {
        super.onCleared()
        generationJob?.cancel()
        aiEngine.unloadModel()
        meshCoordinator.stop()
        acousticModem.stop()
        voiceEngine.release()
    }
}

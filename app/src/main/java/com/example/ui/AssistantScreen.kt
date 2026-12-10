package com.example.ui

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ai.ChatMessageEntity
import com.example.ai.VoicePhase
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AccentTealTint
import com.example.ui.theme.CanvasBg
import com.example.ui.theme.CardSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineBorderStrong
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.MutedSurface
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed
import com.example.viewmodel.AssistantUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AssistantScreen(
    state: AssistantUiState,
    onSendMessage: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onToggleMic: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSelectModel: (String) -> Unit,
    onImportModel: (Uri) -> Unit,
    onDeleteImportedModel: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onToggleHandsFree: (Boolean) -> Unit,
    onToggleVoiceMuted: (Boolean) -> Unit,
    onUpdateModelConfig: (Float?, Int?, Float?, Int?) -> Unit,
    onClearHistory: () -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var draft by rememberSaveable { mutableStateOf("") }
    var showModelSheet by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onToggleMic()
    }

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportModel(uri)
    }

    LaunchedEffect(state.messages.size, state.streamingText.isNotEmpty()) {
        val total = state.messages.size + if (state.streamingText.isNotEmpty()) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    val activeModel = state.availableModels.firstOrNull { it.id == state.modelConfig.selectedModelId }
    val pillLabel = when {
        state.isImportingModel -> "Importing .gguf model..."
        activeModel != null -> "On-device · ${activeModel.displayName}"
        else -> "No local model · Tap to import"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .minimumInteractiveComponentSize()
                    .testTag("model_status_pill")
                    .clickable { showModelSheet = true },
                shape = RoundedCornerShape(50),
                color = CardSurface,
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (activeModel != null) StatusGreen else StatusAmber)
                    )
                    Text(
                        text = pillLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Open model and voice settings",
                        tint = InkMuted,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val phase = state.voiceState.phase
                if (phase != VoicePhase.IDLE) {
                    val phaseColor = when (phase) {
                        VoicePhase.LISTENING -> AccentTeal
                        VoicePhase.THINKING -> StatusAmber
                        VoicePhase.SPEAKING -> StatusGreen
                        VoicePhase.IDLE -> InkMuted
                    }
                    StatusPill(text = phase.label, color = phaseColor)
                }

                if (phase == VoicePhase.SPEAKING) {
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("stop_speaking_button")
                            .clickable(onClick = onStopSpeaking),
                        shape = RoundedCornerShape(50),
                        color = CardSurface,
                        border = BorderStroke(1.dp, HairlineBorderStrong)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = stringResource(R.string.cd_stop_speaking),
                                tint = InkPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Stop",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkPrimary
                            )
                        }
                    }
                } else if (state.voiceState.voiceOutputMuted) {
                    IconButton(
                        onClick = { onToggleVoiceMuted(false) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.VolumeOff,
                            contentDescription = "Unmute spoken replies",
                            tint = InkMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        val bannerText = state.voiceState.notice ?: state.errorMessage
        if (bannerText != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardSurface)
                    .border(1.dp, HairlineBorderStrong, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = bannerText,
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusRed,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismissNotice,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss notice",
                        tint = InkMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (state.messages.isEmpty() && !state.isGenerating && state.voiceState.partialTranscript.isEmpty()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = 420.dp)
                        .padding(horizontal = 24.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(CardSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.Start
                ) {
                    if (activeModel == null) {
                        Text(
                            text = "No GGUF model loaded",
                            style = MaterialTheme.typography.headlineSmall,
                            color = InkPrimary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Select a quantized .gguf model stored on your device. Inference and speech run locally on CPU with no network connection.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = { modelPickerLauncher.launch(arrayOf("*/*")) },
                            enabled = !state.isImportingModel,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentTeal),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("empty_import_model_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (state.isImportingModel) "Importing..." else "Import .gguf file")
                        }
                    } else {
                        Text(
                            text = "Local model ready",
                            style = MaterialTheme.typography.headlineSmall,
                            color = InkPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${activeModel.displayName} runs directly on this device with no internet requests. Type below or tap the microphone to speak.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("assistant_message_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(state.messages, key = { it.id }) { msg ->
                        ConversationRow(msg)
                    }

                    if (state.isGenerating) {
                        item(key = "streaming") {
                            LocalReplyBubble(
                                text = state.streamingText.ifEmpty { "Running local inference..." },
                                modelLabel = activeModel?.displayName ?: "Local model",
                                isStreaming = true
                            )
                        }
                    }

                    if (state.voiceState.partialTranscript.isNotEmpty()) {
                        item(key = "partial_voice") {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Text(
                                    text = state.voiceState.partialTranscript,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = InkSecondary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MutedSurface)
                                        .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Surface(
            color = CardSurface,
            border = BorderStroke(1.dp, HairlineBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val listening = state.voiceState.phase == VoicePhase.LISTENING
                val micEnabled = activeModel != null
                Surface(
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("voice_mic_button")
                        .clickable(enabled = micEnabled) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                            if (granted) onToggleMic() else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                    shape = CircleShape,
                    color = if (listening) AccentTeal else MutedSurface,
                    border = BorderStroke(1.dp, if (listening) AccentTeal else HairlineBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (listening) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = stringResource(R.string.cd_voice_mic),
                            tint = when {
                                listening -> CardSurface
                                micEnabled -> InkPrimary
                                else -> InkMuted
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = {
                        Text(
                            text = when {
                                listening -> "Listening..."
                                activeModel == null -> "Import a .gguf model first"
                                else -> "Write a prompt"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkMuted
                        )
                    },
                    enabled = activeModel != null || state.isGenerating,
                    singleLine = false,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("assistant_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentTeal,
                        unfocusedBorderColor = HairlineBorder,
                        focusedContainerColor = CanvasBg,
                        unfocusedContainerColor = CanvasBg,
                        focusedTextColor = InkPrimary,
                        unfocusedTextColor = InkPrimary
                    )
                )

                val canSend = activeModel != null && draft.isNotBlank() && !state.isGenerating && !state.isImportingModel
                Surface(
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("assistant_send_button")
                        .clickable(enabled = state.isGenerating || canSend) {
                            if (state.isGenerating) {
                                onStopGeneration()
                            } else {
                                val clean = draft.trim()
                                if (clean.isNotEmpty()) {
                                    draft = ""
                                    onSendMessage(clean)
                                }
                            }
                        },
                    shape = CircleShape,
                    color = if (state.isGenerating || canSend) AccentTeal else MutedSurface,
                    border = BorderStroke(1.dp, if (state.isGenerating || canSend) AccentTeal else HairlineBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.isGenerating) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.cd_send_message),
                            tint = if (state.isGenerating || canSend) CardSurface else InkMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }

    if (showModelSheet) {
        ModelSettingsSheet(
            state = state,
            onDismiss = { showModelSheet = false },
            onSelectModel = onSelectModel,
            onImportModelClick = { modelPickerLauncher.launch(arrayOf("*/*")) },
            onDeleteImportedModel = onDeleteImportedModel,
            onRefreshModels = onRefreshModels,
            onToggleHandsFree = onToggleHandsFree,
            onToggleVoiceMuted = onToggleVoiceMuted,
            onUpdateTemperature = { onUpdateModelConfig(it, null, null, null) },
            onUpdateContextLength = { onUpdateModelConfig(null, it, null, null) },
            onUpdateSpeechRate = { onUpdateModelConfig(null, null, it, null) },
            onUpdateThreads = { onUpdateModelConfig(null, null, null, it) },
            onClearHistory = onClearHistory
        )
    }
}

@Composable
private fun ConversationRow(message: ChatMessageEntity) {
    if (message.role == "user") {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterEnd
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AccentTealTint)
                    .border(1.dp, AccentTeal.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkPrimary
                )
            }
        }
    } else {
        val timeText = SimpleDateFormat("HH:mm", Locale.US).format(Date(message.timestampMs))
        LocalReplyBubble(
            text = message.content,
            modelLabel = "${message.modelLabel} · $timeText",
            isStreaming = false
        )
    }
}

@Composable
private fun LocalReplyBubble(
    text: String,
    modelLabel: String,
    isStreaming: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CardSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = InkPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isStreaming) "$modelLabel · Generating..." else modelLabel,
            style = MaterialTheme.typography.labelSmall,
            color = InkMuted
        )
    }
}

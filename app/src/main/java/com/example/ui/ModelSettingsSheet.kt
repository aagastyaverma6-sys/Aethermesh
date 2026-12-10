package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AccentTealTint
import com.example.ui.theme.CardSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.MutedSurface
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed
import com.example.viewmodel.AssistantUiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSettingsSheet(
    state: AssistantUiState,
    onDismiss: () -> Unit,
    onSelectModel: (String) -> Unit,
    onImportModelClick: () -> Unit,
    onDeleteImportedModel: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onToggleHandsFree: (Boolean) -> Unit,
    onToggleVoiceMuted: (Boolean) -> Unit,
    onUpdateTemperature: (Float) -> Unit,
    onUpdateContextLength: (Int) -> Unit,
    onUpdateSpeechRate: (Float) -> Unit,
    onUpdateThreads: (Int) -> Unit,
    onClearHistory: () -> Unit
) {
    var showAdvanced by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CardSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "On-device model & voice",
                        style = MaterialTheme.typography.titleMedium,
                        color = InkPrimary
                    )
                    Text(
                        text = "Runs in-process on CPU with no network calls",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
                IconButton(
                    onClick = onRefreshModels,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("refresh_models_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh local models",
                        tint = InkSecondary
                    )
                }
            }

            if (state.availableModels.isEmpty()) {
                Text(
                    text = "No .gguf model files imported yet. Copy or pick a quantized .gguf file (for example Llama 3.2 1B or Qwen 2.5 0.5B Q4_K_M) stored on your phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MutedSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.availableModels.forEach { model ->
                        val selected = model.id == state.modelConfig.selectedModelId
                        val sizeMb = String.format(Locale.US, "%.1f", model.sizeBytes / (1024f * 1024f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) AccentTealTint else MutedSurface)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) AccentTeal else HairlineBorder,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { onSelectModel(model.id) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = model.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) AccentTeal else InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (model.isReady) "$sizeMb MB · GGUF ready" else "$sizeMb MB · Invalid header",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (model.isReady) StatusGreen else StatusRed
                                )
                            }

                            IconButton(
                                onClick = { onDeleteImportedModel(model.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Remove model file",
                                    tint = InkSecondary
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onImportModelClick,
                enabled = !state.isImportingModel,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("import_model_button"),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, HairlineBorder),
                contentPadding = PaddingValues(vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = AccentTeal,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (state.isImportingModel) "Importing file..." else "Import local .gguf file",
                    style = MaterialTheme.typography.labelMedium,
                    color = InkPrimary
                )
            }

            HorizontalDivider(thickness = 1.dp, color = HairlineBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hands-free conversation",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkPrimary
                    )
                    Text(
                        text = "Listen again automatically after each reply",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
                Switch(
                    checked = state.voiceState.handsFreeEnabled,
                    onCheckedChange = onToggleHandsFree,
                    modifier = Modifier.testTag("hands_free_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mute spoken replies",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkPrimary
                    )
                    Text(
                        text = "Keep responses text-only",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
                Switch(
                    checked = state.voiceState.voiceOutputMuted,
                    onCheckedChange = onToggleVoiceMuted,
                    modifier = Modifier.testTag("mute_voice_switch")
                )
            }

            HorizontalDivider(thickness = 1.dp, color = HairlineBorder)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Runtime parameters",
                    style = MaterialTheme.typography.labelMedium,
                    color = InkSecondary
                )
                Icon(
                    imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Toggle runtime parameters",
                    tint = InkSecondary
                )
            }

            if (showAdvanced) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MutedSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Temperature: ${String.format(Locale.US, "%.2f", state.modelConfig.temperature)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkPrimary
                    )
                    Slider(
                        value = state.modelConfig.temperature,
                        onValueChange = onUpdateTemperature,
                        valueRange = 0f..1.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = AccentTeal,
                            activeTrackColor = AccentTeal
                        )
                    )

                    Text(
                        text = "Context window: ${state.modelConfig.contextLength} tokens",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1024, 2048, 4096).forEach { ctx ->
                            val selected = state.modelConfig.contextLength == ctx
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable { onUpdateContextLength(ctx) },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) AccentTealTint else CardSurface,
                                border = BorderStroke(1.dp, if (selected) AccentTeal else HairlineBorder)
                            ) {
                                Text(
                                    text = "$ctx",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) AccentTeal else InkSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = "CPU threads: ${state.modelConfig.threads}",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(2, 4, 6).forEach { count ->
                            val selected = state.modelConfig.threads == count
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable { onUpdateThreads(count) },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) AccentTealTint else CardSurface,
                                border = BorderStroke(1.dp, if (selected) AccentTeal else HairlineBorder)
                            ) {
                                Text(
                                    text = "$count",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) AccentTeal else InkSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = "Speech rate: ${String.format(Locale.US, "%.1fx", state.modelConfig.speechRate)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkPrimary
                    )
                    Slider(
                        value = state.modelConfig.speechRate,
                        onValueChange = onUpdateSpeechRate,
                        valueRange = 0.7f..1.5f,
                        colors = SliderDefaults.colors(
                            thumbColor = AccentTeal,
                            activeTrackColor = AccentTeal
                        )
                    )
                }
            }

            if (state.messages.isNotEmpty()) {
                TextButton(
                    onClick = {
                        onClearHistory()
                        onDismiss()
                    },
                    modifier = Modifier
                        .align(Alignment.End)
                        .testTag("clear_history_button")
                ) {
                    Text(
                        text = "Clear conversation history",
                        color = StatusRed,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

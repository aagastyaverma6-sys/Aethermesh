package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AcousticModemState
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AccentTealTint
import com.example.ui.theme.CanvasBg
import com.example.ui.theme.CardSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.HairlineBorderStrong
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedSurface
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed

@Composable
fun AcousticModemScreen(
    state: AcousticModemState,
    onMessageChange: (String) -> Unit,
    onHighBandToggle: (Boolean) -> Unit,
    onTransmitPulse: () -> Unit,
    onStopPulse: () -> Unit,
    modifier: Modifier = Modifier
) {
    val presets = listOf("SOS NEED ASSISTANCE", "CHECK IN NORTH POINT", "POWER OUTAGE HERE")

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard(
            title = "Audio FSK signal",
            badgeText = if (state.isTransmitting) "Playing" else "Ready",
            badgeColor = if (state.isTransmitting) StatusRed else AccentTeal
        ) {
            Text(
                text = state.statusText,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.isTransmitting) StatusRed else InkSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CarrierBandButton(
                    title = "Audible band",
                    subtitle = "1.2 / 2.2 kHz",
                    selected = !state.isHighBandUltrasonic,
                    onClick = { onHighBandToggle(false) },
                    modifier = Modifier.weight(1f).testTag("band_audible_button")
                )
                CarrierBandButton(
                    title = "High band",
                    subtitle = "6.8 / 8.2 kHz",
                    selected = state.isHighBandUltrasonic,
                    onClick = { onHighBandToggle(true) },
                    modifier = Modifier.weight(1f).testTag("band_ultrasonic_button")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = state.message,
                onValueChange = onMessageChange,
                label = { Text("Short text payload", style = MaterialTheme.typography.labelSmall) },
                singleLine = true,
                enabled = !state.isTransmitting,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = InkPrimary),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentTeal,
                    unfocusedBorderColor = HairlineBorder,
                    focusedContainerColor = CanvasBg,
                    unfocusedContainerColor = CanvasBg
                ),
                modifier = Modifier.fillMaxWidth().testTag("acoustic_message_input")
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { preset ->
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable(enabled = !state.isTransmitting) { onMessageChange(preset) },
                        color = MutedSurface,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, HairlineBorder)
                    ) {
                        Text(preset, style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            WaveformCanvas(samples = state.waveformSamples, isTransmitting = state.isTransmitting)

            if (state.isTransmitting) {
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = AccentTeal,
                    trackColor = HairlineBorder
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = { if (state.isTransmitting) onStopPulse() else onTransmitPulse() },
                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("transmit_audio_button"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.isTransmitting) StatusRed else AccentTeal,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                Icon(
                    imageVector = if (state.isTransmitting) Icons.Default.Stop else Icons.Default.VolumeUp,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (state.isTransmitting) stringResource(R.string.btn_abort_audio) else stringResource(R.string.btn_transmit_audio),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        SectionCard(title = "Binary & Morse output", badgeText = "${state.message.length * 8} bits") {
            Text("8-bit binary (62.5 bps)", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
            Spacer(modifier = Modifier.height(4.dp))

            val annotatedBits = buildAnnotatedString {
                var rawIdx = 0
                state.bitStream.forEach { ch ->
                    if (ch == ' ') {
                        append(' ')
                    } else {
                        val isActive = state.isTransmitting && rawIdx == state.activeBitIndex
                        val isSent = state.isTransmitting && rawIdx < state.activeBitIndex
                        withStyle(
                            SpanStyle(
                                color = when {
                                    isActive -> StatusRed
                                    isSent -> StatusGreen
                                    else -> InkPrimary
                                },
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal
                            )
                        ) {
                            append(ch)
                        }
                        rawIdx++
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MutedSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = annotatedBits,
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("acoustic_bitstream_text")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("ITU Morse", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MutedSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = state.morseCode.ifEmpty { "None" },
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkPrimary,
                    modifier = Modifier.testTag("acoustic_morse_text")
                )
            }
        }
    }
}

@Composable
private fun CarrierBandButton(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.minimumInteractiveComponentSize().clickable(onClick = onClick),
        color = if (selected) AccentTealTint else CardSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) AccentTeal else HairlineBorder)
    ) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.GraphicEq, contentDescription = null, tint = if (selected) AccentTeal else InkMuted, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(title, style = MaterialTheme.typography.labelMedium, color = if (selected) AccentTeal else InkPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = InkMuted)
            }
        }
    }
}

@Composable
private fun WaveformCanvas(
    samples: List<Float>,
    isTransmitting: Boolean
) {
    val desc = stringResource(R.string.cd_waveform_canvas)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(84.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MutedSurface)
            .border(1.dp, if (isTransmitting) AccentTeal else HairlineBorder, RoundedCornerShape(10.dp))
            .semantics { contentDescription = desc }
            .testTag("waveform_visualizer")
    ) {
        val midY = size.height / 2f
        drawLine(HairlineBorderStrong, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.dp.toPx())
        if (samples.isEmpty()) return@Canvas
        val path = Path()
        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
        samples.forEachIndexed { idx, sample ->
            val x = idx * stepX
            val amp = if (isTransmitting) sample else 0f
            val y = midY - (amp * (size.height * 0.42f))
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = if (isTransmitting) AccentTeal else InkMuted,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

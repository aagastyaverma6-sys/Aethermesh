package com.example.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mesh.PinCategory
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AccentTealTint
import com.example.ui.theme.CanvasBg
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedSurface
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed
import com.example.viewmodel.MeshCommandUiState
import java.util.Locale

@Composable
fun TelemetryAndPinsScreen(
    state: MeshCommandUiState,
    onToggleBatterySaver: () -> Unit,
    onArmPin: (PinCategory?) -> Unit,
    onDropPinNearSelf: (PinCategory) -> Unit,
    onClearPins: () -> Unit,
    onToggleWrongKeyTest: () -> Unit,
    onNavigateToRadarForPin: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard(
            title = "Route telemetry",
            badgeText = if (state.batterySaverEnabled) "Power saver" else "Active",
            badgeColor = if (state.batterySaverEnabled) StatusAmber else StatusGreen
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val effColor = when {
                    state.meshHopEfficiencyPct >= 75 -> StatusGreen
                    state.meshHopEfficiencyPct >= 40 -> StatusAmber
                    else -> StatusRed
                }
                MetricTile(
                    label = "Route efficiency",
                    value = "${state.meshHopEfficiencyPct}%",
                    sublabel = state.activeRoute?.let { "${it.hopCount} hop(s) · ${it.totalLatencyMs} ms" } ?: "Standby",
                    accentColor = effColor,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Peers",
                    value = "${state.connectedPeerCount}/${(state.nodes.size - 1).coerceAtLeast(1)}",
                    sublabel = "${state.onlineNodeCount} online",
                    accentColor = AccentTeal,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("Recent transmissions", style = MaterialTheme.typography.labelSmall, color = InkMuted)
            Spacer(modifier = Modifier.height(4.dp))
            EfficiencySparkline(samples = state.efficiencyHistory)

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MutedSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.BatterySaver,
                        contentDescription = null,
                        tint = if (state.batterySaverEnabled) StatusAmber else InkSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("Power saver", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
                        Text("Slows radar animations", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                }
                Switch(
                    checked = state.batterySaverEnabled,
                    onCheckedChange = { onToggleBatterySaver() },
                    modifier = Modifier
                        .testTag("battery_saver_switch")
                        .semantics { contentDescription = "Toggle power saver" }
                )
            }
        }

        SectionCard(
            title = "Map pins",
            badgeText = "${state.pins.size}",
            headerAction = if (state.pins.isNotEmpty()) {
                {
                    IconButton(
                        onClick = onClearPins,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_pins_button")
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Clear pins", tint = InkSecondary)
                    }
                }
            } else null
        ) {
            Text(
                text = "Tap a category to place on the map, or drop near your current position.",
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PinCategory.entries.chunked(2).forEach { rowCats ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowCats.forEach { cat ->
                            val armed = state.armedPinCategory == cat
                            val color = pinColor(cat)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (armed) color.copy(alpha = 0.08f) else MutedSurface)
                                    .border(1.dp, if (armed) color else HairlineBorder, RoundedCornerShape(10.dp))
                                    .padding(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("pin_arm_${cat.name.lowercase()}")
                                        .clickable {
                                            onArmPin(cat)
                                            onNavigateToRadarForPin()
                                        }
                                ) {
                                    Icon(Icons.Default.PushPin, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(cat.label, style = MaterialTheme.typography.labelMedium, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedButton(
                                    onClick = { onDropPinNearSelf(cat) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("pin_quick_drop_${cat.name.lowercase()}"),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, HairlineBorder),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Text("Drop here", style = MaterialTheme.typography.labelSmall, color = InkPrimary)
                                }
                            }
                        }
                    }
                }
            }

            if (state.pins.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MutedSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    state.pins.take(5).forEach { pin ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "${pin.category.label} (${String.format(Locale.US, "%+.1f", pin.xKm)}, ${String.format(Locale.US, "%+.1f", pin.yKm)} km)",
                                style = MaterialTheme.typography.bodySmall,
                                color = pinColor(pin.category)
                            )
                            Text("${pin.propagatedCount} peer(s)", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                        }
                    }
                }
            }
        }

        val inspection = state.latestPacketInspection
        SectionCard(
            title = "AES-128 packet inspector",
            badgeText = inspection?.packetType ?: "Idle",
            badgeColor = if (inspection?.decryptionVerified == false) StatusRed else AccentTeal
        ) {
            if (inspection == null) {
                Text(
                    text = "No packets sent yet. Send a message, drop a pin, or send an SOS alert to inspect encrypted bytes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${inspection.packetId} · ${inspection.sourceNode} -> ${inspection.targetNode}", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
                        Text(inspection.keyFingerprint, style = MaterialTheme.typography.labelSmall, color = InkMuted)
                    }
                    OutlinedButton(
                        onClick = onToggleWrongKeyTest,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("toggle_wrong_key_button"),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, if (state.simulateWrongKey) StatusRed else HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (state.simulateWrongKey) StatusRed.copy(alpha = 0.08f) else AccentTealTint
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, tint = if (state.simulateWrongKey) StatusRed else AccentTeal, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (state.simulateWrongKey) "Restore key" else "Test wrong key",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.simulateWrongKey) StatusRed else AccentTeal
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                val statusColor = if (inspection.decryptionVerified) StatusGreen else StatusRed
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(statusColor.copy(alpha = 0.08f))
                        .border(1.dp, statusColor.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (inspection.decryptionVerified) Icons.Default.LockOpen else Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(inspection.statusDetail, style = MaterialTheme.typography.labelSmall, color = statusColor)
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("Encrypted hex (IV + ciphertext)", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MutedSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                        .padding(10.dp)
                        .horizontalScroll(rememberScrollState())
                ) {
                    Text(inspection.rawCiphertextHex, fontFamily = MonoFontFamily, fontSize = 10.sp, lineHeight = 14.sp, color = InkPrimary)
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (inspection.decryptionVerified) "Decrypted payload" else "Decryption error",
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MutedSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                        .padding(10.dp)
                        .horizontalScroll(rememberScrollState())
                ) {
                    Text(inspection.decryptedJson, fontFamily = MonoFontFamily, fontSize = 10.sp, lineHeight = 14.sp, color = statusColor)
                }
            }
        }
    }
}

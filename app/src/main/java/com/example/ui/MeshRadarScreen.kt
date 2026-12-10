package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.mesh.LogSeverity
import com.example.mesh.NodeRole
import com.example.mesh.P2pCommsMessage
import com.example.mesh.PinCategory
import com.example.mesh.TerminalLogEntry
import com.example.transport.BleMode
import com.example.transport.BleRadioStatus
import com.example.transport.BtClassicStatus
import com.example.transport.WifiP2pStatus
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AccentTealTint
import com.example.ui.theme.CanvasBg
import com.example.ui.theme.CardSurface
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
import kotlin.math.roundToInt

@Composable
fun MeshRadarScreen(
    state: MeshCommandUiState,
    radioPermissions: Array<String>,
    onRadioPermissionsResult: () -> Unit,
    onToggleNormalBle: () -> Unit,
    onToggleLongRangeBle: () -> Unit,
    onToggleBtClassic: () -> Unit,
    onToggleWifiDirect: () -> Unit,
    onCreateWifiDirectGroup: () -> Unit,
    onConnectWifiDirectPeer: (String) -> Unit,
    onDragNode: (String, Float, Float) -> Unit,
    onTapNode: (String?) -> Unit,
    onToggleNodeOnline: (String) -> Unit,
    onRescanPeers: () -> Unit,
    onToggleBlackout: () -> Unit,
    onBroadcastSos: () -> Unit,
    onSendP2pMessage: (String) -> Unit,
    onUpdateRangeKm: (Float) -> Unit,
    onArmPin: (PinCategory?) -> Unit,
    onDropPinAt: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var messageDraft by rememberSaveable { mutableStateOf("") }
    val radioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onRadioPermissionsResult()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard(
            title = "Radios",
            badgeText = "${state.connectedPeerCount} connected",
            badgeColor = if (state.connectedPeerCount > 0) StatusGreen else InkSecondary,
            headerAction = if (
                state.bleStatus == BleRadioStatus.PERMISSION_REQUIRED ||
                state.wifiDirectStatus == WifiP2pStatus.PERMISSION_REQUIRED
            ) {
                {
                    OutlinedButton(
                        onClick = { radioPermissionLauncher.launch(radioPermissions) },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, StatusAmber),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("grant_radios_pill")
                    ) {
                        Text("Allow radios", style = MaterialTheme.typography.labelSmall, color = StatusAmber)
                    }
                }
            } else null
        ) {
            val normalBleActive = state.bleMode == BleMode.NORMAL && state.bleStatus == BleRadioStatus.ACTIVE
            val longRangeBleActive = state.bleMode == BleMode.LONG_RANGE && state.bleStatus == BleRadioStatus.ACTIVE
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RadioTile(
                    title = "LAN / Hotspot",
                    subtitle = state.localIpAddress?.let { "$it:${state.localTcpPort}" } ?: "No Wi-Fi LAN",
                    active = state.localIpAddress != null,
                    icon = Icons.Default.Wifi,
                    onClick = onRescanPeers,
                    modifier = Modifier.weight(1f).testTag("radio_tile_lan")
                )
                RadioTile(
                    title = "Normal BLE",
                    subtitle = when {
                        state.bleStatus == BleRadioStatus.PERMISSION_REQUIRED -> "Permission needed"
                        state.bleStatus == BleRadioStatus.BLUETOOTH_DISABLED -> "Bluetooth is off"
                        state.bleStatus == BleRadioStatus.UNSUPPORTED -> "Not supported"
                        state.bleMode == BleMode.NORMAL -> "BLE 1M active"
                        state.bleMode == BleMode.OFF -> "Off"
                        else -> "BLE 1M"
                    },
                    active = normalBleActive,
                    statusLabel = when {
                        normalBleActive -> "On"
                        state.bleMode == BleMode.OFF -> "Off"
                        else -> "Standby"
                    },
                    icon = Icons.Default.Bluetooth,
                    onClick = {
                        if (state.bleStatus == BleRadioStatus.PERMISSION_REQUIRED) {
                            radioPermissionLauncher.launch(radioPermissions)
                        } else {
                            onToggleNormalBle()
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("radio_tile_normal_ble")
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RadioTile(
                    title = "Long-range BLE",
                    subtitle = when {
                        state.bleStatus == BleRadioStatus.PERMISSION_REQUIRED -> "Permission needed"
                        state.bleStatus == BleRadioStatus.BLUETOOTH_DISABLED -> "Bluetooth is off"
                        state.bleStatus == BleRadioStatus.UNSUPPORTED -> "Not supported"
                        state.bleMode == BleMode.LONG_RANGE && state.bleCapabilities.codedPhySupported -> "Coded PHY active"
                        state.bleMode == BleMode.LONG_RANGE -> "Extended scan"
                        state.bleCapabilities.codedPhySupported -> "Coded PHY ready"
                        else -> "Extended scan"
                    },
                    active = longRangeBleActive,
                    statusLabel = when {
                        longRangeBleActive -> "On"
                        state.bleMode == BleMode.OFF -> "Off"
                        else -> "Standby"
                    },
                    icon = Icons.Default.Sensors,
                    onClick = {
                        if (state.bleStatus == BleRadioStatus.PERMISSION_REQUIRED) {
                            radioPermissionLauncher.launch(radioPermissions)
                        } else {
                            onToggleLongRangeBle()
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("radio_tile_hyprange")
                )
                val btcActive = state.btClassicEnabled && state.btClassicStatus == BtClassicStatus.ACTIVE
                RadioTile(
                    title = "Bluetooth Classic",
                    subtitle = when (state.btClassicStatus) {
                        BtClassicStatus.ACTIVE -> "Listening for paired"
                        BtClassicStatus.PERMISSION_REQUIRED -> "Permission needed"
                        BtClassicStatus.BLUETOOTH_DISABLED -> "Bluetooth is off"
                        BtClassicStatus.UNSUPPORTED -> "Not supported"
                        BtClassicStatus.STANDBY -> "Off"
                    },
                    active = btcActive,
                    icon = Icons.Default.BluetoothConnected,
                    onClick = {
                        if (state.btClassicStatus == BtClassicStatus.PERMISSION_REQUIRED) {
                            radioPermissionLauncher.launch(radioPermissions)
                        } else {
                            onToggleBtClassic()
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("radio_tile_bt_classic")
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            val wfdActive = state.wifiDirectEnabled && state.wifiDirectStatus != WifiP2pStatus.STANDBY
            RadioTile(
                title = "Wi-Fi Direct",
                subtitle = when (state.wifiDirectStatus) {
                    WifiP2pStatus.CONNECTED_GROUP_OWNER -> "Hosting group"
                    WifiP2pStatus.CONNECTED_CLIENT -> "Connected (${state.wifiDirectGroupOwnerIp ?: "P2P"})"
                    WifiP2pStatus.DISCOVERING -> "${state.wifiDirectPeers.size} nearby"
                    WifiP2pStatus.PERMISSION_REQUIRED -> "Permission needed"
                    WifiP2pStatus.WIFI_DISABLED -> "Turn on Wi-Fi"
                    WifiP2pStatus.UNSUPPORTED -> "Not supported"
                    WifiP2pStatus.STANDBY -> "Off"
                },
                active = wfdActive,
                icon = Icons.Default.WifiTethering,
                onClick = {
                    if (state.wifiDirectStatus == WifiP2pStatus.PERMISSION_REQUIRED) {
                        radioPermissionLauncher.launch(radioPermissions)
                    } else {
                        onToggleWifiDirect()
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("radio_tile_wifi_direct")
            )

            if (state.wifiDirectEnabled) {
                Spacer(modifier = Modifier.height(10.dp))
                val firstPeer = state.wifiDirectPeers.firstOrNull { !it.isConnected }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MutedSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = firstPeer?.let { "Found ${it.deviceName}" } ?: "Scanning Wi-Fi Direct peers...",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            if (firstPeer != null) onConnectWifiDirectPeer(firstPeer.deviceAddress)
                            else onCreateWifiDirectGroup()
                        },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, AccentTeal),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(if (firstPeer != null) "Connect" else "Host group", style = MaterialTheme.typography.labelSmall, color = AccentTeal)
                    }
                }
            }
        }

        if (state.rerouteAlertBanner != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardSurface)
                    .border(1.dp, if (state.activeRoute == null) StatusRed else StatusAmber, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = state.rerouteAlertBanner,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.activeRoute == null) StatusRed else StatusAmber
                )
            }
        }

        SectionCard(
            title = "Nearby device map",
            badgeText = "${state.meshHopEfficiencyPct}% efficiency",
            badgeColor = if (state.meshHopEfficiencyPct >= 75) StatusGreen else StatusAmber
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Pin:", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                PinCategory.entries.forEach { cat ->
                    val armed = state.armedPinCategory == cat
                    val color = pinColor(cat)
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("radar_arm_pin_${cat.name.lowercase()}")
                            .clickable { onArmPin(cat) },
                        shape = RoundedCornerShape(50),
                        color = if (armed) color.copy(alpha = 0.12f) else MutedSurface,
                        border = BorderStroke(1.dp, if (armed) color else HairlineBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(pinIcon(cat), contentDescription = cat.label, tint = color, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (armed) "Tap map" else cat.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (armed) color else InkSecondary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .heightIn(max = 360.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MutedSurface)
                    .border(1.dp, if (state.armedPinCategory != null) StatusAmber else HairlineBorder, RoundedCornerShape(14.dp))
            ) {
                RadarCanvas(
                    state = state,
                    onDragNode = onDragNode,
                    onTapNode = onTapNode,
                    onDropPinAt = onDropPinAt,
                    modifier = Modifier.fillMaxSize()
                )
                if (state.nodes.size <= 1) {
                    Text(
                        text = "No nearby devices found yet. Enable a radio on another device to connect.",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            val selectedNode = state.nodes.firstOrNull { it.id == state.selectedNodeId }
            if (selectedNode != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MutedSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${selectedNode.label} · ${selectedNode.transport}", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
                        Text("ID ${selectedNode.id}", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                    }
                    if (selectedNode.role != NodeRole.SELF) {
                        OutlinedButton(
                            onClick = { onToggleNodeOnline(selectedNode.id) },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("toggle_selected_node_button"),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, if (selectedNode.isOnline) StatusRed else StatusGreen)
                        ) {
                            Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (selectedNode.isOnline) "Mute" else "Restore", style = MaterialTheme.typography.labelSmall)
                        }
                    } else {
                        IconButton(onClick = { onTapNode(null) }) {
                            Icon(Icons.Default.Close, contentDescription = "Close details", tint = InkMuted)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val rangeM = (state.linkRangeKm * if (state.longRangeBleEnabled) 1450 else 1000).roundToInt()
                Text("Range: ${rangeM}m", style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.width(104.dp))
                Slider(
                    value = state.linkRangeKm,
                    onValueChange = onUpdateRangeKm,
                    valueRange = 0.5f..4.5f,
                    modifier = Modifier.weight(1f).testTag("link_range_slider"),
                    colors = SliderDefaults.colors(thumbColor = AccentTeal, activeTrackColor = AccentTeal)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (state.bleStatus == BleRadioStatus.PERMISSION_REQUIRED || state.wifiDirectStatus == WifiP2pStatus.PERMISSION_REQUIRED) {
                            radioPermissionLauncher.launch(radioPermissions)
                        }
                        onRescanPeers()
                    },
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("rescan_peers_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, HairlineBorder)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Scan radios", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
                }
                OutlinedButton(
                    onClick = onToggleBlackout,
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("blackout_toggle_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (state.blackoutActive) StatusAmber else HairlineBorder)
                ) {
                    Text(
                        text = if (state.blackoutActive) "End outage test" else "Test outage",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (state.blackoutActive) StatusAmber else InkPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onBroadcastSos,
                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("broadcast_sos_button"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = StatusRed, contentColor = Color.White)
            ) {
                Text(stringResource(R.string.btn_broadcast_sos), style = MaterialTheme.typography.labelMedium)
            }
        }

        SectionCard(title = "Direct messages", badgeText = "${state.p2pMessages.size}") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = messageDraft,
                    onValueChange = { messageDraft = it },
                    placeholder = { Text("Write an encrypted message", style = MaterialTheme.typography.bodySmall, color = InkMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).testTag("p2p_message_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentTeal,
                        unfocusedBorderColor = HairlineBorder,
                        focusedContainerColor = CanvasBg,
                        unfocusedContainerColor = CanvasBg
                    )
                )
                Button(
                    onClick = {
                        if (messageDraft.isNotBlank()) {
                            onSendP2pMessage(messageDraft)
                            messageDraft = ""
                        }
                    },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("send_p2p_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentTeal, contentColor = Color.White)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send direct message", modifier = Modifier.size(18.dp))
                }
            }

            if (state.p2pMessages.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.p2pMessages.take(8).forEach { msg -> DirectMessageRow(msg) }
                }
            }
        }

        SectionCard(title = "Activity log", badgeText = "${state.terminalLogs.size}") {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MutedSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                    .padding(10.dp)
                    .testTag("terminal_log_list"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(state.terminalLogs, key = { it.id }) { entry ->
                    ActivityLogRow(entry)
                }
            }
        }
    }
}

@Composable
private fun RadioTile(
    title: String,
    subtitle: String,
    active: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    statusLabel: String = if (active) "On" else "Standby"
) {
    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) AccentTealTint else MutedSurface)
            .border(1.dp, if (active) AccentTeal else HairlineBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = title, tint = if (active) AccentTeal else InkSecondary, modifier = Modifier.size(16.dp))
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) AccentTeal else InkMuted
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.labelMedium, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DirectMessageRow(msg: P2pCommsMessage) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MutedSurface)
            .border(1.dp, if (msg.isSos) StatusRed else HairlineBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "${msg.senderName} · ${msg.transport}",
                style = MaterialTheme.typography.labelSmall,
                color = if (msg.isSos) StatusRed else AccentTeal
            )
            Text(msg.timestamp, style = MaterialTheme.typography.labelSmall, color = InkMuted)
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(msg.body, style = MaterialTheme.typography.bodySmall, color = InkPrimary)
    }
}

@Composable
private fun ActivityLogRow(entry: TerminalLogEntry) {
    val color = when (entry.severity) {
        LogSeverity.INFO -> InkSecondary
        LogSeverity.SUCCESS -> StatusGreen
        LogSeverity.WARNING -> StatusAmber
        LogSeverity.CRITICAL -> StatusRed
        LogSeverity.REROUTE -> StatusAmber
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(entry.timestamp.take(8), fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall, color = InkMuted)
        Spacer(modifier = Modifier.width(6.dp))
        Text(entry.tag, fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall, color = color)
        Spacer(modifier = Modifier.width(6.dp))
        Text(entry.message, style = MaterialTheme.typography.bodySmall, color = InkPrimary)
    }
}

package com.example.viewmodel

import android.os.Build
import androidx.compose.runtime.Immutable
import com.example.ai.ChatMessageEntity
import com.example.ai.LocalModelOption
import com.example.ai.OfflineModelConfig
import com.example.ai.OfflineVoiceUiState
import com.example.crypto.EncryptedPacketInspection
import com.example.mesh.MeshEfficiencySample
import com.example.mesh.MeshLink
import com.example.mesh.MeshNode
import com.example.mesh.P2pCommsMessage
import com.example.mesh.PacketPulseState
import com.example.mesh.PinCategory
import com.example.mesh.RouteResult
import com.example.mesh.TacticalPin
import com.example.mesh.TerminalLogEntry
import com.example.transport.BleCapabilities
import com.example.transport.BleMode
import com.example.transport.BleRadioStatus
import com.example.transport.BtClassicStatus
import com.example.transport.DiscoveredWifiDirectPeer
import com.example.transport.WifiP2pStatus

@Immutable
data class AssistantUiState(
    val messages: List<ChatMessageEntity> = emptyList(),
    val streamingText: String = "",
    val isGenerating: Boolean = false,
    val isImportingModel: Boolean = false,
    val errorMessage: String? = null,
    val availableModels: List<LocalModelOption> = emptyList(),
    val modelConfig: OfflineModelConfig = OfflineModelConfig(),
    val voiceState: OfflineVoiceUiState = OfflineVoiceUiState()
)

@Immutable
data class MeshCommandUiState(
    val selfNodeId: String = "AETH-0000",
    val selfCallsign: String = Build.MODEL ?: "Android Device",
    val nodes: List<MeshNode> = emptyList(),
    val links: List<MeshLink> = emptyList(),
    val pins: List<TacticalPin> = emptyList(),
    val p2pMessages: List<P2pCommsMessage> = emptyList(),
    val armedPinCategory: PinCategory? = null,
    val selectedNodeId: String? = null,
    val linkRangeKm: Float = 2.5f,
    val blackoutActive: Boolean = false,
    val batterySaverEnabled: Boolean = false,
    val activeRoute: RouteResult? = null,
    val isRouteRerouted: Boolean = false,
    val rerouteAlertBanner: String? = null,
    val connectedPeerCount: Int = 0,
    val onlineNodeCount: Int = 1,
    val meshHopEfficiencyPct: Int = 100,
    val avgLatencyMs: Int = 0,
    val efficiencyHistory: List<MeshEfficiencySample> = emptyList(),
    val packetPulse: PacketPulseState = PacketPulseState(),
    val terminalLogs: List<TerminalLogEntry> = emptyList(),
    val latestPacketInspection: EncryptedPacketInspection? = null,
    val simulateWrongKey: Boolean = false,
    val bleStatus: BleRadioStatus = BleRadioStatus.PERMISSION_REQUIRED,
    val bleMode: BleMode = BleMode.NORMAL,
    val bleCapabilities: BleCapabilities = BleCapabilities(
        bleSupported = true,
        codedPhySupported = false,
        extendedAdvSupported = false,
        hypRangeActive = false,
        bleMode = BleMode.NORMAL
    ),
    val longRangeBleEnabled: Boolean = false,
    val btClassicEnabled: Boolean = false,
    val btClassicStatus: BtClassicStatus = BtClassicStatus.STANDBY,
    val wifiDirectEnabled: Boolean = false,
    val wifiDirectStatus: WifiP2pStatus = WifiP2pStatus.STANDBY,
    val wifiDirectGroupOwnerIp: String? = null,
    val wifiDirectIsGroupOwner: Boolean = false,
    val wifiDirectPeers: List<DiscoveredWifiDirectPeer> = emptyList(),
    val lanActive: Boolean = false,
    val localIpAddress: String? = null,
    val localTcpPort: Int = 0
)

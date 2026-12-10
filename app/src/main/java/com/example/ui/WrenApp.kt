package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.mesh.PinCategory
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AccentTealTint
import com.example.ui.theme.CanvasBg
import com.example.ui.theme.CardSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StatusAmber
import com.example.viewmodel.AetherViewModel
import com.example.viewmodel.MeshCommandUiState
import kotlin.random.Random

private data class AetherTab(
    val labelRes: Int,
    val icon: ImageVector,
    val tag: String
)

private val AETHER_TABS = listOf(
    AetherTab(R.string.tab_chat, Icons.Default.ChatBubbleOutline, "nav_tab_chat"),
    AetherTab(R.string.tab_network, Icons.Default.Hub, "nav_tab_network"),
    AetherTab(R.string.tab_packets, Icons.Default.Lock, "nav_tab_packets"),
    AetherTab(R.string.tab_audio, Icons.Default.GraphicEq, "nav_tab_audio")
)

@Composable
fun AetherApp(
    viewModel: AetherViewModel = viewModel()
) {
    val meshState by viewModel.meshState.collectAsStateWithLifecycle()
    val acousticState by viewModel.acousticState.collectAsStateWithLifecycle()
    val chatState by viewModel.chatState.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    val dropPinNearSelf: (PinCategory) -> Unit = { cat ->
        val angle = Random.nextDouble(0.0, Math.PI * 2.0)
        val dist = Random.nextDouble(0.35, 1.15)
        viewModel.dropPinAt(
            xKm = (Math.cos(angle) * dist).toFloat(),
            yKm = (Math.sin(angle) * dist).toFloat(),
            categoryOverride = cat
        )
    }

    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
    ) {
        val isWide = maxWidth >= 900.dp

        Scaffold(
            containerColor = CanvasBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                AetherTopBar(
                    meshState = meshState,
                    onToggleBatterySaver = viewModel::toggleBatterySaver,
                    modifier = Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    )
                )
            },
            bottomBar = {
                if (!isWide) {
                    Column(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                        HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
                        NavigationBar(
                            containerColor = CardSurface,
                            tonalElevation = 0.dp
                        ) {
                            AETHER_TABS.forEachIndexed { index, tab ->
                                val label = stringResource(tab.labelRes)
                                NavigationBarItem(
                                    selected = selectedTab == index,
                                    onClick = { selectedTab = index },
                                    icon = { Icon(tab.icon, contentDescription = label) },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag(tab.tag),
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = AccentTeal,
                                        selectedTextColor = AccentTeal,
                                        indicatorColor = AccentTealTint,
                                        unselectedIconColor = InkMuted,
                                        unselectedTextColor = InkMuted
                                    )
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWide) {
                    NavigationRail(containerColor = CardSurface) {
                        AETHER_TABS.forEachIndexed { index, tab ->
                            val label = stringResource(tab.labelRes)
                            NavigationRailItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Icon(tab.icon, contentDescription = label) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag(tab.tag),
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = AccentTeal,
                                    selectedTextColor = AccentTeal,
                                    indicatorColor = AccentTealTint,
                                    unselectedIconColor = InkMuted,
                                    unselectedTextColor = InkMuted
                                )
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentModifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 860.dp)

                    when (selectedTab) {
                        0 -> AssistantScreen(
                            state = chatState,
                            onSendMessage = { viewModel.sendChatMessage(it, viaVoice = false) },
                            onStopGeneration = viewModel::stopGeneration,
                            onToggleMic = viewModel::toggleVoiceMic,
                            onStopSpeaking = viewModel::stopVoiceSpeaking,
                            onSelectModel = viewModel::selectModel,
                            onImportModel = viewModel::importLocalModel,
                            onDeleteImportedModel = viewModel::deleteLocalModel,
                            onRefreshModels = viewModel::refreshLocalModels,
                            onToggleHandsFree = viewModel::setHandsFree,
                            onToggleVoiceMuted = viewModel::setVoiceMuted,
                            onUpdateModelConfig = viewModel::updateModelConfig,
                            onClearHistory = viewModel::clearChatHistory,
                            onDismissNotice = {
                                viewModel.clearVoiceNotice()
                                viewModel.clearChatError()
                            },
                            modifier = contentModifier
                        )
                        1 -> MeshRadarScreen(
                            state = meshState,
                            radioPermissions = viewModel.getRequiredRadioPermissions(),
                            onRadioPermissionsResult = viewModel::onRadioPermissionsResult,
                            onToggleNormalBle = viewModel::toggleNormalBle,
                            onToggleLongRangeBle = { viewModel.toggleLongRangeBle() },
                            onToggleBtClassic = { viewModel.toggleBtClassic() },
                            onToggleWifiDirect = { viewModel.toggleWifiDirect() },
                            onCreateWifiDirectGroup = viewModel::createWifiDirectGroup,
                            onConnectWifiDirectPeer = viewModel::connectWifiDirectPeer,
                            onDragNode = viewModel::onNodeDrag,
                            onTapNode = viewModel::selectNode,
                            onToggleNodeOnline = viewModel::toggleNodeOnline,
                            onRescanPeers = viewModel::rescanPeers,
                            onToggleBlackout = viewModel::toggleDisasterBlackout,
                            onBroadcastSos = viewModel::broadcastSosPacket,
                            onSendP2pMessage = viewModel::sendP2pMessage,
                            onUpdateRangeKm = viewModel::updateLinkRange,
                            onArmPin = viewModel::armPinCategory,
                            onDropPinAt = { x, y -> viewModel.dropPinAt(x, y) },
                            modifier = contentModifier
                        )
                        2 -> TelemetryAndPinsScreen(
                            state = meshState,
                            onToggleBatterySaver = viewModel::toggleBatterySaver,
                            onArmPin = viewModel::armPinCategory,
                            onDropPinNearSelf = dropPinNearSelf,
                            onClearPins = viewModel::clearPins,
                            onToggleWrongKeyTest = viewModel::toggleSimulateWrongKey,
                            onNavigateToRadarForPin = { selectedTab = 1 },
                            modifier = contentModifier
                        )
                        3 -> AcousticModemScreen(
                            state = acousticState,
                            onMessageChange = viewModel::updateAcousticMessage,
                            onHighBandToggle = viewModel::setAcousticHighBand,
                            onTransmitPulse = viewModel::transmitAudioPulse,
                            onStopPulse = viewModel::stopAudioPulse,
                            modifier = contentModifier
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AetherTopBar(
    meshState: MeshCommandUiState,
    onToggleBatterySaver: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth().background(CardSurface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    color = InkPrimary
                )
                Text(
                    text = if (meshState.connectedPeerCount == 0) {
                        "Local device · ${meshState.selfNodeId}"
                    } else {
                        "${meshState.connectedPeerCount} peer(s) connected · ${meshState.selfNodeId}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }

            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("header_battery_saver_button")
                    .clickable(onClick = onToggleBatterySaver),
                shape = RoundedCornerShape(50),
                color = if (meshState.batterySaverEnabled) StatusAmber.copy(alpha = 0.1f) else CanvasBg,
                border = BorderStroke(1.dp, if (meshState.batterySaverEnabled) StatusAmber else HairlineBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.BatterySaver,
                        contentDescription = stringResource(R.string.cd_battery_saver),
                        tint = if (meshState.batterySaverEnabled) StatusAmber else InkSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (meshState.batterySaverEnabled) "Saver on" else "Normal",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (meshState.batterySaverEnabled) StatusAmber else InkSecondary
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
    }
}

package com.example.mesh

import android.app.Application
import android.os.Build
import android.provider.Settings
import com.example.crypto.EncryptedPacket
import com.example.crypto.TacticalCrypto
import com.example.transport.BleMeshTransport
import com.example.transport.BleMode
import com.example.transport.BleRadioStatus
import com.example.transport.BtClassicMeshTransport
import com.example.transport.DiscoveredBlePeer
import com.example.transport.DiscoveredBtClassicPeer
import com.example.transport.DiscoveredLanPeer
import com.example.transport.DiscoveredWifiDirectPeer
import com.example.transport.LanMeshTransport
import com.example.transport.WifiP2pMeshTransport
import com.example.viewmodel.MeshCommandUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

private const val PEER_STALE_MS = 16_000L

class MeshCoordinator(
    application: Application,
    private val scope: CoroutineScope
) {
    private val selfNodeId: String = deriveStableNodeId(application)
    private var selfCallsign: String = (Build.MODEL ?: "Android").take(16)

    private val _state = MutableStateFlow(
        MeshCommandUiState(selfNodeId = selfNodeId, selfCallsign = selfCallsign)
    )
    val state: StateFlow<MeshCommandUiState> = _state.asStateFlow()

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val lanPeers = ConcurrentHashMap<String, DiscoveredLanPeer>()
    private val blePeers = ConcurrentHashMap<String, DiscoveredBlePeer>()
    private val btClassicPeers = ConcurrentHashMap<String, DiscoveredBtClassicPeer>()
    private val wifiDirectPeers = ConcurrentHashMap<String, DiscoveredWifiDirectPeer>()
    private val manualOfflinePeers = ConcurrentHashMap.newKeySet<String>()
    private val customNodePositions = ConcurrentHashMap<String, Pair<Float, Float>>()
    private val seenPacketIds = LinkedHashSet<String>()

    private var logCounter = 0L
    private var msgCounter = 0L
    private var packetSeq = 100
    private var pinCounter = 0
    private var lastDeliveredPath: List<String> = emptyList()
    private var latestEncryptedPacket: EncryptedPacket? = null
    private var pulseJob: Job? = null

    private val lanTransport = LanMeshTransport(
        context = application,
        scope = scope,
        selfNodeId = selfNodeId,
        getSelfName = { selfCallsign },
        onPeerDiscovered = { peer ->
            val isNew = !lanPeers.containsKey(peer.nodeId) && !blePeers.containsKey(peer.nodeId)
            lanPeers[peer.nodeId] = peer
            if (isNew) {
                appendLog("LAN", "Found ${peer.deviceName} (${peer.ipAddress}:${peer.tcpPort})", LogSeverity.SUCCESS)
            }
            rebuildTopology("LAN_DISCOVERY")
        },
        onPacketReceived = { wireJson, label, senderInfo -> handleIncomingWirePacket(wireJson, label, senderInfo) },
        onStatusChanged = { active, localIp, tcpPort ->
            _state.update { it.copy(lanActive = active, localIpAddress = localIp, localTcpPort = tcpPort) }
        }
    )

    private val bleTransport = BleMeshTransport(
        context = application,
        selfNodeId = selfNodeId,
        getSelfName = { selfCallsign },
        onPeerDiscovered = { peer ->
            val isNew = !blePeers.containsKey(peer.nodeId) && !lanPeers.containsKey(peer.nodeId)
            blePeers[peer.nodeId] = peer
            if (isNew) {
                val label = if (peer.isCodedPhy) "Coded PHY" else "BLE"
                appendLog("BLE", "Found $label peer ${peer.deviceName} (${peer.rssiDbm} dBm)", LogSeverity.SUCCESS)
            }
            rebuildTopology("BLE_DISCOVERY")
        },
        onPacketReceived = { wireJson, label, senderInfo -> handleIncomingWirePacket(wireJson, label, senderInfo) },
        onStatusChanged = { status, caps ->
            _state.update { it.copy(bleStatus = status, bleCapabilities = caps) }
        }
    )

    private val btClassicTransport = BtClassicMeshTransport(
        context = application,
        scope = scope,
        selfNodeId = selfNodeId,
        getSelfName = { selfCallsign },
        onPeerDiscovered = { peer ->
            val isNew = !btClassicPeers.containsKey(peer.nodeId)
            btClassicPeers[peer.nodeId] = peer
            if (isNew) {
                appendLog("BT", "Found Bluetooth Classic device ${peer.deviceName}", LogSeverity.SUCCESS)
            }
            rebuildTopology("BT_DISCOVERY")
        },
        onPacketReceived = { wireJson, label, senderInfo -> handleIncomingWirePacket(wireJson, label, senderInfo) },
        onStatusChanged = { status ->
            _state.update { it.copy(btClassicStatus = status) }
        }
    )

    private val wifiP2pTransport = WifiP2pMeshTransport(
        context = application,
        onPeersUpdated = { peers ->
            wifiDirectPeers.clear()
            peers.forEach { wifiDirectPeers[it.nodeId] = it }
            _state.update { it.copy(wifiDirectPeers = peers) }
            if (peers.isNotEmpty()) {
                appendLog("WFD", "Wi-Fi Direct found ${peers.size} nearby device(s).", LogSeverity.INFO)
            }
            rebuildTopology("WFD_PEERS")
        },
        onGroupConnectionUpdated = { groupFormed, isGroupOwner, goIp ->
            _state.update { it.copy(wifiDirectGroupOwnerIp = goIp, wifiDirectIsGroupOwner = isGroupOwner) }
            if (groupFormed) lanTransport.sendDiscoveryBurst()
        },
        onStatusChanged = { status -> _state.update { it.copy(wifiDirectStatus = status) } },
        onEventLog = { tag, message, isError ->
            appendLog(tag, message, if (isError) LogSeverity.WARNING else LogSeverity.INFO)
        }
    )

    init {
        initializeMesh()
        lanTransport.start()
        bleTransport.start()
        startPeerPruner()
    }

    private fun deriveStableNodeId(app: Application): String {
        val raw = Settings.Secure.getString(app.contentResolver, Settings.Secure.ANDROID_ID)
            ?: (Build.MODEL + Build.DEVICE)
        val suffix = abs(raw.hashCode()).toString(16).uppercase(Locale.US).padStart(4, '0').take(4)
        return "AETH-$suffix"
    }

    private fun nowTs(): String = timeFormat.format(Date())

    private fun initializeMesh() {
        val selfNode = MeshRouter.buildSelfNode(selfNodeId, selfCallsign)
        val bleCaps = bleTransport.getCapabilities()
        val bootLogs = listOf(
            TerminalLogEntry(++logCounter, nowTs(), "INIT", "Aether-Mesh node ready ($selfNodeId • $selfCallsign).", LogSeverity.INFO),
            TerminalLogEntry(
                ++logCounter,
                nowTs(),
                "RADIO",
                if (bleCaps.codedPhySupported && bleCaps.extendedAdvSupported) {
                    "BLE 5+ Coded PHY supported — switch on Long-range BLE for extra reach."
                } else {
                    "Standard BLE and LAN discovery listening."
                },
                LogSeverity.INFO
            ),
            TerminalLogEntry(++logCounter, nowTs(), "CRYPTO", "${TacticalCrypto.KEY_FINGERPRINT} active.", LogSeverity.SUCCESS)
        )
        _state.update {
            it.copy(
                nodes = listOf(selfNode),
                terminalLogs = bootLogs,
                bleStatus = bleTransport.checkStatus(),
                bleCapabilities = bleCaps,
                btClassicStatus = btClassicTransport.checkStatus(),
                wifiDirectStatus = wifiP2pTransport.checkStatus()
            )
        }
    }

    private fun startPeerPruner() {
        scope.launch {
            while (isActive) {
                delay(3000)
                val now = System.currentTimeMillis()
                var changed = false

                lanPeers.entries.removeIf { entry ->
                    val expired = now - entry.value.lastSeenMs > PEER_STALE_MS
                    if (expired) {
                        appendLog("LAN", "${entry.value.deviceName} timed out.", LogSeverity.WARNING)
                        changed = true
                    }
                    expired
                }
                blePeers.entries.removeIf { entry ->
                    val expired = now - entry.value.lastSeenMs > PEER_STALE_MS
                    if (expired) {
                        appendLog("BLE", "${entry.value.deviceName} left BLE range.", LogSeverity.WARNING)
                        changed = true
                    }
                    expired
                }
                btClassicPeers.entries.removeIf { entry ->
                    val expired = now - entry.value.lastSeenMs > PEER_STALE_MS * 2
                    if (expired) {
                        appendLog("BT", "${entry.value.deviceName} timed out.", LogSeverity.WARNING)
                        changed = true
                    }
                    expired
                }
                if (changed) rebuildTopology("TIMEOUT")
            }
        }
    }

    fun getRequiredRadioPermissions(): Array<String> =
        (bleTransport.requiredPermissions().toList() +
            btClassicTransport.requiredPermissions().toList() +
            wifiP2pTransport.requiredPermissions().toList()).distinct().toTypedArray()

    fun onRadioPermissionsResult() {
        val bleStatus = bleTransport.checkStatus()
        _state.update {
            it.copy(
                bleStatus = bleStatus,
                bleCapabilities = bleTransport.getCapabilities(),
                btClassicStatus = btClassicTransport.checkStatus(),
                wifiDirectStatus = wifiP2pTransport.checkStatus()
            )
        }
        if (bleStatus == BleRadioStatus.ACTIVE && _state.value.bleMode != BleMode.OFF) {
            bleTransport.start()
            val modeLabel = if (_state.value.bleMode == BleMode.LONG_RANGE) "Long-range BLE" else "Normal BLE"
            appendLog("BLE", "$modeLabel scanning started.", LogSeverity.SUCCESS)
        } else if (bleStatus == BleRadioStatus.BLUETOOTH_DISABLED) {
            appendLog("BLE", "Turn on Bluetooth to use BLE or Bluetooth Classic.", LogSeverity.WARNING)
        }
        if (_state.value.btClassicEnabled) btClassicTransport.start()
        if (_state.value.wifiDirectEnabled) wifiP2pTransport.start()
    }

    fun setBleMode(mode: BleMode) {
        val current = _state.value.bleMode
        if (current == mode) return
        val caps = bleTransport.getCapabilities()
        bleTransport.setBleMode(mode)
        if (mode == BleMode.OFF) {
            blePeers.clear()
        }
        _state.update {
            it.copy(
                bleMode = mode,
                longRangeBleEnabled = mode == BleMode.LONG_RANGE,
                bleCapabilities = bleTransport.getCapabilities()
            )
        }
        when (mode) {
            BleMode.NORMAL -> appendLog("BLE", "Normal BLE (1M) enabled.", LogSeverity.SUCCESS)
            BleMode.LONG_RANGE -> appendLog(
                "BLE",
                if (caps.codedPhySupported) {
                    "Long-range BLE (Coded PHY) enabled."
                } else {
                    "Long-range BLE scan enabled; Coded PHY depends on device hardware."
                },
                if (caps.codedPhySupported) LogSeverity.SUCCESS else LogSeverity.WARNING
            )
            BleMode.OFF -> appendLog("BLE", "BLE radio turned off.", LogSeverity.INFO)
        }
        rebuildTopology("BLE_MODE")
    }

    fun toggleNormalBle() {
        val next = if (_state.value.bleMode == BleMode.NORMAL) BleMode.OFF else BleMode.NORMAL
        setBleMode(next)
    }

    fun toggleLongRangeBle(enabled: Boolean? = null) {
        val next = when (enabled) {
            true -> BleMode.LONG_RANGE
            false -> if (_state.value.bleMode == BleMode.LONG_RANGE) BleMode.OFF else _state.value.bleMode
            null -> if (_state.value.bleMode == BleMode.LONG_RANGE) BleMode.OFF else BleMode.LONG_RANGE
        }
        setBleMode(next)
    }

    fun toggleBtClassic(enabled: Boolean? = null) {
        val next = enabled ?: !_state.value.btClassicEnabled
        _state.update { it.copy(btClassicEnabled = next) }
        if (next) {
            btClassicTransport.start()
            appendLog("BT", "Bluetooth Classic listening for nearby paired devices.", LogSeverity.SUCCESS)
        } else {
            btClassicTransport.stop()
            btClassicPeers.clear()
            appendLog("BT", "Bluetooth Classic turned off.", LogSeverity.INFO)
            rebuildTopology("BT_STOP")
        }
    }

    fun toggleWifiDirect(enabled: Boolean? = null) {
        val next = enabled ?: !_state.value.wifiDirectEnabled
        _state.update { it.copy(wifiDirectEnabled = next) }
        if (next) {
            wifiP2pTransport.start()
        } else {
            wifiP2pTransport.stop()
            wifiDirectPeers.clear()
            _state.update {
                it.copy(wifiDirectPeers = emptyList(), wifiDirectGroupOwnerIp = null, wifiDirectIsGroupOwner = false)
            }
            appendLog("WFD", "Wi-Fi Direct stopped.", LogSeverity.INFO)
            rebuildTopology("WFD_STOP")
        }
    }

    fun createWifiDirectGroup() {
        if (!_state.value.wifiDirectEnabled) {
            _state.update { it.copy(wifiDirectEnabled = true) }
            wifiP2pTransport.start()
        }
        wifiP2pTransport.createGroup()
    }

    fun connectWifiDirectPeer(deviceAddress: String) {
        if (!_state.value.wifiDirectEnabled) {
            _state.update { it.copy(wifiDirectEnabled = true) }
            wifiP2pTransport.start()
        }
        wifiP2pTransport.connectToPeer(deviceAddress)
    }

    fun rescanPeers() {
        lanTransport.sendDiscoveryBurst()
        val bleStatus = bleTransport.checkStatus()
        _state.update { it.copy(bleStatus = bleStatus, bleCapabilities = bleTransport.getCapabilities()) }
        if (bleStatus == BleRadioStatus.ACTIVE && _state.value.bleMode != BleMode.OFF) bleTransport.rescan()
        if (_state.value.btClassicEnabled) btClassicTransport.rescan()
        if (_state.value.wifiDirectEnabled) wifiP2pTransport.discoverPeers()
        appendLog("SCAN", "Scanning for nearby devices.", LogSeverity.INFO)
    }

    fun onNodeDrag(nodeId: String, newXKm: Float, newYKm: Float) {
        if (nodeId == selfNodeId) return
        customNodePositions[nodeId] = newXKm.coerceIn(-4.7f, 4.7f) to newYKm.coerceIn(-4.7f, 4.7f)
        rebuildTopology("DRAG")
    }

    fun updateLinkRange(rangeKm: Float) {
        _state.update { it.copy(linkRangeKm = rangeKm.coerceIn(0.5f, 4.5f)) }
        rebuildTopology("RANGE")
    }

    fun selectNode(nodeId: String?) {
        _state.update { it.copy(selectedNodeId = nodeId) }
    }

    fun toggleNodeOnline(nodeId: String) {
        if (nodeId == selfNodeId) return
        val muted = if (manualOfflinePeers.remove(nodeId)) false else {
            manualOfflinePeers.add(nodeId)
            true
        }
        appendLog(
            "NODE",
            if (muted) "Marked $nodeId offline to test rerouting." else "Restored $nodeId online.",
            if (muted) LogSeverity.WARNING else LogSeverity.SUCCESS
        )
        rebuildTopology(if (muted) "NODE_DOWN" else "NODE_UP")
    }

    fun toggleDisasterBlackout() {
        val next = !_state.value.blackoutActive
        val peerIds = _state.value.nodes.filter { it.role != NodeRole.SELF }.map { it.id }
        if (next) {
            if (peerIds.isEmpty()) {
                appendLog("TEST", "No nearby devices connected yet. Pair a second device first.", LogSeverity.WARNING)
                return
            }
            manualOfflinePeers.add(peerIds.first())
            val msg = if (peerIds.size >= 2) {
                "Outage test: disconnected ${peerIds.first()}; checking alternate routes."
            } else {
                "Outage test: disconnected sole peer ${peerIds.first()}."
            }
            appendLog("TEST", msg, LogSeverity.CRITICAL)
        } else {
            manualOfflinePeers.clear()
            appendLog("TEST", "Outage test ended; peers restored.", LogSeverity.SUCCESS)
        }
        _state.update { it.copy(blackoutActive = next) }
        rebuildTopology(if (next) "BLACKOUT" else "RESTORE")
    }

    private fun rebuildTopology(reasonTag: String) {
        val selfNode = MeshRouter.buildSelfNode(selfNodeId, selfCallsign)
        val allIds = (lanPeers.keys + blePeers.keys + btClassicPeers.keys + wifiDirectPeers.keys).distinct()
        val peerNodes = allIds.map { id ->
            val lan = lanPeers[id]
            val ble = blePeers[id]
            val btc = btClassicPeers[id]
            val wfd = wifiDirectPeers[id]
            val name = lan?.deviceName ?: ble?.deviceName ?: btc?.deviceName ?: wfd?.deviceName ?: id
            val distMeters = ble?.distanceMeters ?: btc?.distanceMeters ?: if (wfd != null) 25f else 12f
            val pos = customNodePositions[id] ?: MeshRouter.computePeerRadarPosition(id, distMeters)
            val tags = buildList {
                if (lan != null) add("LAN")
                if (ble != null) add(if (ble.isCodedPhy) "Coded PHY" else "BLE")
                if (btc != null) add("BT")
                if (wfd != null) add(if (wfd.isConnected) "WFD" else "WFD Scan")
            }
            val isCoded = (ble?.isCodedPhy == true) || (_state.value.bleMode == BleMode.LONG_RANGE && ble != null)
            MeshNode(
                id = id,
                label = name,
                role = NodeRole.REAL_PEER,
                xKm = pos.first,
                yKm = pos.second,
                isOnline = !manualOfflinePeers.contains(id),
                signalDbm = ble?.rssiDbm ?: btc?.rssiDbm ?: -42,
                transport = tags.joinToString(" + ").ifEmpty { "Local" },
                ipAddress = lan?.ipAddress ?: wfd?.groupOwnerAddress,
                tcpPort = lan?.tcpPort ?: if (wfd?.isConnected == true) 45873 else null,
                bleAddress = ble?.bleAddress,
                isCodedPhy = isCoded,
                btClassicAddress = btc?.btAddress,
                wifiDirectAddress = wfd?.deviceAddress,
                wifiDirectConnected = wfd?.isConnected == true,
                distanceMeters = distMeters,
                lastSeenMs = maxOf(lan?.lastSeenMs ?: 0L, ble?.lastSeenMs ?: 0L, btc?.lastSeenMs ?: 0L, wfd?.lastSeenMs ?: 0L)
            )
        }

        val allNodes = listOf(selfNode) + peerNodes
        val rangeKm = _state.value.linkRangeKm
        val rawLinks = MeshRouter.buildLinks(allNodes, rangeKm)
        val targetPeer = peerNodes.filter { it.isOnline }.maxByOrNull { it.distanceMeters }
        val newRoute = targetPeer?.let { MeshRouter.findShortestPath(allNodes, rawLinks, selfNodeId, it.id) }
        val brokenAt = MeshRouter.isRouteBroken(lastDeliveredPath, allNodes, rangeKm)

        var isRerouted = _state.value.isRouteRerouted
        var rerouteBanner = _state.value.rerouteAlertBanner
        if (brokenAt != null && newRoute != null && newRoute.path != lastDeliveredPath) {
            isRerouted = true
            val pathStr = newRoute.path.joinToString(" -> ")
            rerouteBanner = "Rerouted around $brokenAt via $pathStr"
            appendLog("REROUTE", "Link lost at $brokenAt. Rerouted via $pathStr.", LogSeverity.REROUTE)
            lastDeliveredPath = newRoute.path
        } else if (brokenAt != null && newRoute == null) {
            isRerouted = false
            rerouteBanner = "Link lost at $brokenAt with no alternate route."
        } else if (newRoute != null) {
            if (!_state.value.blackoutActive && (reasonTag == "RESTORE" || reasonTag == "NODE_UP")) {
                isRerouted = false
                rerouteBanner = null
            }
            if (lastDeliveredPath.isEmpty()) lastDeliveredPath = newRoute.path
        } else if (peerNodes.isEmpty()) {
            isRerouted = false
            rerouteBanner = null
            lastDeliveredPath = emptyList()
        }

        val styledLinks = MeshRouter.buildLinks(allNodes, rangeKm, newRoute?.path.orEmpty(), isRerouted)
        val eff = when {
            newRoute != null -> MeshRouter.computeEfficiencyPct(newRoute.hopCount, newRoute.totalLatencyMs, true)
            peerNodes.isEmpty() -> 100
            else -> 0
        }

        _state.update {
            it.copy(
                nodes = allNodes,
                links = styledLinks,
                activeRoute = newRoute,
                isRouteRerouted = isRerouted,
                rerouteAlertBanner = rerouteBanner,
                connectedPeerCount = MeshRouter.countConnectedPeers(allNodes, styledLinks, selfNodeId),
                onlineNodeCount = allNodes.count { node -> node.isOnline },
                meshHopEfficiencyPct = eff,
                avgLatencyMs = newRoute?.totalLatencyMs ?: 0
            )
        }
    }

    fun sendP2pMessage(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val current = _state.value
        val onlinePeers = current.nodes.filter { it.role != NodeRole.SELF && it.isOnline }
        val pktId = "MSG-0${++packetSeq}"
        val payloadJson = JSONObject().apply {
            put("type", "P2P_CHAT")
            put("packet_id", pktId)
            put("src", selfNodeId)
            put("src_name", selfCallsign)
            put("msg", clean)
            put("ts", nowTs())
        }
        val encrypted = TacticalCrypto.encryptJsonPayload(
            pktId, "Message", selfNodeId,
            if (onlinePeers.isEmpty()) "Local" else "${onlinePeers.size} peer(s)",
            payloadJson, nowTs()
        )
        latestEncryptedPacket = encrypted
        val inspection = TacticalCrypto.inspectAndDecrypt(encrypted, current.simulateWrongKey)
        _state.update { state ->
            state.copy(
                latestPacketInspection = inspection,
                p2pMessages = (listOf(
                    P2pCommsMessage(++msgCounter, selfNodeId, "$selfCallsign (You)", clean,
                        if (onlinePeers.isEmpty()) "Local" else onlinePeers.first().transport, true, false, true, nowTs())
                ) + state.p2pMessages).take(40)
            )
        }
        if (onlinePeers.isEmpty()) {
            appendLog("TX", "[$pktId] Encrypted locally; no nearby devices connected yet.", LogSeverity.WARNING)
            return
        }
        dispatchEncryptedPacket(encrypted, onlinePeers)
    }

    fun broadcastSosPacket() {
        val current = _state.value
        val onlinePeers = current.nodes.filter { it.role != NodeRole.SELF && it.isOnline }
        val pktId = "SOS-0${++packetSeq}"
        val payloadJson = JSONObject().apply {
            put("type", "SOS_CRITICAL_ALERT")
            put("packet_id", pktId)
            put("src", selfNodeId)
            put("src_name", selfCallsign)
            put("dst", if (onlinePeers.isEmpty()) "BROADCAST" else onlinePeers.joinToString(",") { it.id })
            put("msg", "SOS alert from $selfCallsign")
            put("ts", nowTs())
        }
        val encrypted = TacticalCrypto.encryptJsonPayload(
            pktId, "SOS", selfNodeId,
            if (onlinePeers.isEmpty()) "No peers" else "${onlinePeers.size} peer(s)",
            payloadJson, nowTs()
        )
        latestEncryptedPacket = encrypted
        val inspection = TacticalCrypto.inspectAndDecrypt(encrypted, current.simulateWrongKey)
        _state.update { state ->
            state.copy(
                latestPacketInspection = inspection,
                p2pMessages = (listOf(
                    P2pCommsMessage(++msgCounter, selfNodeId, "$selfCallsign (You)", "SOS alert sent",
                        if (onlinePeers.isEmpty()) "Local" else "Mesh", true, true, true, nowTs())
                ) + state.p2pMessages).take(40)
            )
        }
        if (onlinePeers.isEmpty()) {
            val sample = MeshEfficiencySample(current.efficiencyHistory.size + 1, 0, 0, 0, false)
            _state.update { it.copy(meshHopEfficiencyPct = 0, efficiencyHistory = (it.efficiencyHistory + sample).takeLast(12)) }
            appendLog("SOS", "[$pktId] Encrypted SOS ready (${encrypted.cipherBytes.size}B); no peers reachable.", LogSeverity.CRITICAL)
            return
        }
        dispatchEncryptedPacket(encrypted, onlinePeers)
    }

    private fun dispatchEncryptedPacket(encrypted: EncryptedPacket, peers: List<MeshNode>) {
        val wireJson = encrypted.toWireJson(ttl = 3, visited = listOf(selfNodeId))
        appendLog("TX", "[${encrypted.packetId}] Sending ${encrypted.cipherBytes.size}B encrypted packet.", LogSeverity.INFO)
        scope.launch {
            val startMs = System.currentTimeMillis()
            var deliveredCount = 0
            val wfdGoIp = _state.value.wifiDirectGroupOwnerIp
            val wfdIsGo = _state.value.wifiDirectIsGroupOwner

            for (peer in peers) {
                var sent = false
                if (peer.ipAddress != null && peer.tcpPort != null) {
                    sent = lanTransport.sendEncryptedPacket(peer.ipAddress, peer.tcpPort, wireJson)
                    if (sent) appendLog("LAN", "[${encrypted.packetId}] Delivered to ${peer.label}.", LogSeverity.SUCCESS)
                }
                if (!sent && peer.wifiDirectConnected && !wfdIsGo && wfdGoIp != null) {
                    sent = lanTransport.sendEncryptedPacket(wfdGoIp, 45873, wireJson)
                    if (sent) appendLog("WFD", "[${encrypted.packetId}] Delivered via Wi-Fi Direct to ${peer.label}.", LogSeverity.SUCCESS)
                }
                if (!sent && peer.bleAddress != null && _state.value.bleMode != BleMode.OFF) {
                    sent = bleTransport.sendEncryptedPacket(peer.bleAddress, wireJson, _state.value.bleMode == BleMode.LONG_RANGE || peer.isCodedPhy)
                    if (sent) appendLog("BLE", "[${encrypted.packetId}] Delivered over BLE to ${peer.label}.", LogSeverity.SUCCESS)
                }
                if (!sent && peer.btClassicAddress != null) {
                    sent = btClassicTransport.sendEncryptedPacket(peer.btClassicAddress, wireJson)
                    if (sent) appendLog("BT", "[${encrypted.packetId}] Delivered over Bluetooth Classic to ${peer.label}.", LogSeverity.SUCCESS)
                }
                if (sent) {
                    deliveredCount++
                    animatePacketPulse(encrypted.packetId, listOf(selfNodeId, peer.id), _state.value.isRouteRerouted)
                } else {
                    appendLog("TX", "[${encrypted.packetId}] Could not reach ${peer.label}.", LogSeverity.WARNING)
                }
            }

            val elapsedMs = (System.currentTimeMillis() - startMs).toInt().coerceAtLeast(6)
            val eff = MeshRouter.computeEfficiencyPct(1, elapsedMs, deliveredCount > 0)
            val sample = MeshEfficiencySample(_state.value.efficiencyHistory.size + 1, if (deliveredCount > 0) 1 else 0, elapsedMs, eff, deliveredCount > 0)
            _state.update {
                it.copy(meshHopEfficiencyPct = eff, avgLatencyMs = elapsedMs, efficiencyHistory = (it.efficiencyHistory + sample).takeLast(12))
            }
        }
    }

    private fun handleIncomingWirePacket(wireJson: String, transportLabel: String, senderInfo: String) {
        val parsed = TacticalCrypto.parseAndDecryptWireEnvelope(wireJson, _state.value.simulateWrongKey) ?: return
        val pkt = parsed.packet
        synchronized(seenPacketIds) {
            if (!seenPacketIds.add(pkt.packetId)) return
            if (seenPacketIds.size > 150) seenPacketIds.remove(seenPacketIds.first())
        }
        latestEncryptedPacket = pkt
        _state.update { it.copy(latestPacketInspection = parsed.inspection) }
        val obj = parsed.decryptedObject ?: run {
            appendLog("CRYPTO", "[${pkt.packetId}] Could not decrypt packet from $senderInfo.", LogSeverity.CRITICAL)
            return
        }
        val type = obj.optString("type")
        val srcName = obj.optString("src_name", pkt.sourceNode)
        when (type) {
            "P2P_CHAT", "SOS_CRITICAL_ALERT" -> {
                val isSos = type == "SOS_CRITICAL_ALERT"
                val msgText = obj.optString("msg", "")
                _state.update { state ->
                    state.copy(
                        p2pMessages = (listOf(
                            P2pCommsMessage(++msgCounter, pkt.sourceNode, srcName, msgText, transportLabel, false, isSos, true, nowTs())
                        ) + state.p2pMessages).take(40)
                    )
                }
                appendLog(if (isSos) "SOS" else "MSG", "[${pkt.packetId}] $srcName ($transportLabel): $msgText", if (isSos) LogSeverity.CRITICAL else LogSeverity.SUCCESS)
                animatePacketPulse(pkt.packetId, listOf(pkt.sourceNode, selfNodeId), false)
            }
            "TACTICAL_CROWD_PIN" -> {
                val cat = runCatching { PinCategory.valueOf(obj.optString("category", PinCategory.MEDICAL_AID.name)) }
                    .getOrDefault(PinCategory.MEDICAL_AID)
                val pin = TacticalPin(
                    id = obj.optString("pin_id", "PIN-${++pinCounter}"),
                    category = cat,
                    xKm = obj.optDouble("x_km", 0.0).toFloat(),
                    yKm = obj.optDouble("y_km", 0.0).toFloat(),
                    authorNode = srcName,
                    timestamp = nowTs(),
                    propagatedCount = 1
                )
                _state.update { it.copy(pins = (listOf(pin) + it.pins).take(24)) }
                appendLog("PIN", "[${pkt.packetId}] Added ${cat.label} pin from $srcName.", LogSeverity.WARNING)
            }
        }
    }

    private fun animatePacketPulse(pktId: String, path: List<String>, isRerouted: Boolean) {
        if (path.size < 2) return
        pulseJob?.cancel()
        pulseJob = scope.launch {
            val stepDelay = if (_state.value.batterySaverEnabled) 55L else 28L
            val steps = if (_state.value.batterySaverEnabled) 6 else 10
            for (seg in 0 until path.size - 1) {
                for (step in 0..steps) {
                    _state.update {
                        it.copy(packetPulse = PacketPulseState(true, path, seg, step.toFloat() / steps, pktId, isRerouted))
                    }
                    delay(stepDelay)
                }
            }
            _state.update { it.copy(packetPulse = PacketPulseState(isActive = false)) }
        }
    }

    fun armPinCategory(category: PinCategory?) {
        _state.update { state -> state.copy(armedPinCategory = if (state.armedPinCategory == category) null else category) }
    }

    fun dropPinAt(xKm: Float, yKm: Float, categoryOverride: PinCategory? = null) {
        val current = _state.value
        val category = categoryOverride ?: current.armedPinCategory ?: return
        val clampedX = xKm.coerceIn(-4.6f, 4.6f)
        val clampedY = yKm.coerceIn(-4.6f, 4.6f)
        val pinId = "PIN-${++pinCounter}"
        val onlinePeers = current.nodes.filter { it.role != NodeRole.SELF && it.isOnline }
        val pin = TacticalPin(pinId, category, clampedX, clampedY, selfCallsign, nowTs(), onlinePeers.size)
        val pktId = "PIN-0${++packetSeq}"
        val pinPayload = JSONObject().apply {
            put("type", "TACTICAL_CROWD_PIN")
            put("pin_id", pinId)
            put("category", category.name)
            put("label", category.label)
            put("x_km", (clampedX * 100f).roundToInt() / 100f)
            put("y_km", (clampedY * 100f).roundToInt() / 100f)
            put("author", selfNodeId)
            put("src_name", selfCallsign)
            put("ts", nowTs())
        }
        val encrypted = TacticalCrypto.encryptJsonPayload(pktId, "Pin:${category.shortCode}", selfNodeId, "${onlinePeers.size} peer(s)", pinPayload, nowTs())
        latestEncryptedPacket = encrypted
        _state.update {
            it.copy(
                pins = (listOf(pin) + it.pins).take(24),
                armedPinCategory = null,
                latestPacketInspection = TacticalCrypto.inspectAndDecrypt(encrypted, current.simulateWrongKey)
            )
        }
        appendLog("PIN", "[$pktId] Dropped ${category.label} pin.", LogSeverity.INFO)
        if (onlinePeers.isNotEmpty()) dispatchEncryptedPacket(encrypted, onlinePeers)
    }

    fun clearPins() {
        _state.update { it.copy(pins = emptyList()) }
        appendLog("PIN", "Cleared map pins.", LogSeverity.INFO)
    }

    fun toggleSimulateWrongKey() {
        val nextWrong = !_state.value.simulateWrongKey
        _state.update {
            it.copy(
                simulateWrongKey = nextWrong,
                latestPacketInspection = latestEncryptedPacket?.let { pkt -> TacticalCrypto.inspectAndDecrypt(pkt, nextWrong) }
            )
        }
        appendLog(
            "CRYPTO",
            if (nextWrong) "Testing wrong decryption key." else "Restored shared encryption key.",
            if (nextWrong) LogSeverity.WARNING else LogSeverity.SUCCESS
        )
    }

    fun toggleBatterySaver() {
        val next = !_state.value.batterySaverEnabled
        _state.update { it.copy(batterySaverEnabled = next) }
        appendLog("POWER", if (next) "Power saver enabled." else "Power saver disabled.", LogSeverity.INFO)
    }

    fun appendLog(tag: String, message: String, severity: LogSeverity) {
        val entry = TerminalLogEntry(++logCounter, nowTs(), tag, message, severity)
        _state.update { it.copy(terminalLogs = (listOf(entry) + it.terminalLogs).take(60)) }
    }

    fun stop() {
        lanTransport.stop()
        bleTransport.stop()
        btClassicTransport.stop()
        wifiP2pTransport.stop()
        pulseJob?.cancel()
    }
}

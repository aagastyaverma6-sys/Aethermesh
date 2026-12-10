package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AetherDatabase
import com.example.ai.ChatHistoryRepository
import com.example.ai.OfflineAiEngine
import com.example.ai.OfflineModelConfig
import com.example.audio.encodeToBinary
import com.example.audio.encodeToMorse
import com.example.crypto.TacticalCrypto
import com.example.mesh.MeshNode
import com.example.mesh.MeshRouter
import com.example.mesh.NodeRole
import com.example.transport.BleMeshTransport
import com.example.transport.BleMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WrenLogicTest {

    @Test
    fun aes128WireEnvelopeRoundtrip() {
        val payload = JSONObject().apply {
            put("type", "P2P_CHAT")
            put("src", "AETH-1111")
            put("src_name", "Phone")
            put("msg", "Hello tablet")
        }

        val encrypted = TacticalCrypto.encryptJsonPayload(
            packetId = "MSG-101",
            packetType = "Message",
            sourceNode = "AETH-1111",
            targetNode = "AETH-2222",
            jsonPayload = payload,
            timestamp = "06:10:00"
        )

        val wireJson = encrypted.toWireJson(ttl = 3, visited = listOf("AETH-1111"))
        assertTrue(wireJson.contains("AETHER_AES128_V1"))
        val parsed = TacticalCrypto.parseAndDecryptWireEnvelope(wireJson, useWrongKeyForTest = false)
        assertNotNull(parsed)
        assertTrue(parsed!!.inspection.decryptionVerified)
        assertEquals("Hello tablet", parsed.decryptedObject!!.getString("msg"))

        val badParsed = TacticalCrypto.parseAndDecryptWireEnvelope(wireJson, useWrongKeyForTest = true)
        assertNotNull(badParsed)
        assertFalse(badParsed!!.inspection.decryptionVerified)
    }

    @Test
    fun adaptiveRoutingReroutesWhenRelayGoesOffline() {
        val self = MeshRouter.buildSelfNode("AETH-0000", "Phone")
        val relayA = MeshNode("AETH-AAAA", "TabletA", NodeRole.REAL_PEER, 1.0f, 0.0f, isOnline = true)
        val relayB = MeshNode("AETH-BBBB", "TabletB", NodeRole.REAL_PEER, 0.5f, 1.1f, isOnline = true)
        val gateway = MeshNode("AETH-CCCC", "RelayC", NodeRole.REAL_PEER, 2.0f, 0.8f, isOnline = true)

        val nodes = listOf(self, relayA, relayB, gateway)
        val links = MeshRouter.buildLinks(nodes, rangeKm = 1.8f)
        val primary = MeshRouter.findShortestPath(nodes, links, "AETH-0000", "AETH-CCCC")
        assertNotNull(primary)
        assertTrue(primary!!.path.contains("AETH-AAAA"))

        val afterOutage = nodes.map { if (it.id == "AETH-AAAA") it.copy(isOnline = false) else it }
        val brokenAt = MeshRouter.isRouteBroken(primary.path, afterOutage, 1.8f)
        assertEquals("AETH-AAAA", brokenAt)

        val newLinks = MeshRouter.buildLinks(afterOutage, rangeKm = 1.8f)
        val reroute = MeshRouter.findShortestPath(afterOutage, newLinks, "AETH-0000", "AETH-CCCC")
        assertNotNull(reroute)
        assertFalse(reroute!!.path.contains("AETH-AAAA"))
        assertTrue(reroute.path.contains("AETH-BBBB"))
    }

    @Test
    fun fskAndRssiDistanceEstimationWork() {
        assertEquals("01010011 01001111 01010011", encodeToBinary("SOS"))
        assertEquals("... --- ...", encodeToMorse("SOS"))
        val nearMeters = MeshRouter.estimateDistanceMetersFromRssi(-59)
        val farMeters = MeshRouter.estimateDistanceMetersFromRssi(-85)
        assertTrue(farMeters > nearMeters)
    }

    @Test
    fun codedPhyExtendsLinkRange() {
        val self = MeshRouter.buildSelfNode("AETH-0000", "Phone")
        val stdPeer = MeshNode("AETH-1111", "TabStd", NodeRole.REAL_PEER, 2.4f, 0.0f, isOnline = true, isCodedPhy = false)
        val codedPeer = MeshNode("AETH-2222", "TabCoded", NodeRole.REAL_PEER, 2.4f, 0.0f, isOnline = true, isCodedPhy = true)

        assertTrue(MeshRouter.buildLinks(listOf(self, stdPeer), rangeKm = 2.0f).isEmpty())
        assertEquals(1, MeshRouter.buildLinks(listOf(self, codedPeer), rangeKm = 2.0f).size)
    }

    @Test
    fun offlineEngineValidatesGgufHeadersAndRequiresModelFile() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
        val validFile = File(modelsDir, "tiny-test.gguf")
        val bogusFile = File(modelsDir, "not-a-model.gguf")
        try {
            validFile.writeBytes(byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte(), 3, 0, 0, 0))
            bogusFile.writeBytes("NOPE1234".toByteArray())

            assertTrue(OfflineAiEngine.isGgufFileName("tiny-test.gguf"))
            assertFalse(OfflineAiEngine.isGgufFileName("notes.txt"))
            assertTrue(OfflineAiEngine.hasGgufMagic(validFile))
            assertFalse(OfflineAiEngine.hasGgufMagic(bogusFile))

            val engine = OfflineAiEngine(context)
            val listed = engine.listAvailableModels()
            assertTrue(listed.any { it.displayName == "tiny-test.gguf" && it.isReady })
            assertTrue(listed.any { it.displayName == "not-a-model.gguf" && !it.isReady })

            var threw = false
            try {
                engine.streamReply("Hello", emptyList(), OfflineModelConfig(selectedModelId = "")).first()
            } catch (_: IllegalStateException) {
                threw = true
            }
            assertTrue(threw)
        } finally {
            validFile.delete()
            bogusFile.delete()
        }
    }

    @Test
    fun localRoomDatabasePersistsAndClearsChatHistory() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AetherDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = ChatHistoryRepository(db.chatDao())
            repo.saveMessage("user", "Are any devices nearby?", "qwen2.5-0.5b.gguf", viaVoice = false)
            repo.saveMessage("assistant", "Checking local peer list.", "qwen2.5-0.5b.gguf", viaVoice = false)

            val saved = repo.messages.first()
            assertEquals(2, saved.size)
            assertEquals("user", saved[0].role)
            assertEquals("assistant", saved[1].role)

            repo.clearHistory()
            assertTrue(repo.messages.first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun bleModeSwitchesBetweenNormalLongRangeAndOff() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val transport = BleMeshTransport(
            context = context,
            selfNodeId = "AETH-TEST",
            getSelfName = { "Tester" },
            onPeerDiscovered = {},
            onPacketReceived = { _, _, _ -> },
            onStatusChanged = { _, _ -> }
        )

        assertEquals(BleMode.NORMAL, transport.getBleMode())
        assertEquals(BleMode.NORMAL, transport.getCapabilities().bleMode)

        transport.setBleMode(BleMode.LONG_RANGE)
        assertEquals(BleMode.LONG_RANGE, transport.getBleMode())

        transport.setBleMode(BleMode.OFF)
        assertEquals(BleMode.OFF, transport.getBleMode())

        transport.setHypRangeEnabled(false)
        assertEquals(BleMode.NORMAL, transport.getBleMode())
    }
}

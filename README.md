# Aether-Mesh

Aether-Mesh is an offline Android app for direct device-to-device messaging, AES-128 packet inspection, audio FSK signaling, and on-device `.gguf` language model execution with voice input and speech output.

## Features

- **On-Device GGUF Runtime & Voice (`ai/`, `ui/AssistantScreen.kt`)**
  - **Local inference (`OfflineAiEngine`):** Runs quantized `.gguf` models directly inside the app process via `llamacpp-kotlin` (`llama.cpp` native `arm64-v8a` / `x86_64`) with zero network calls and no fallback templates.
  - **Local history (`AetherDatabase`):** Stores messages in SQLite via Room on the device.
  - **Offline voice (`OfflineVoiceEngine`):** Supports on-device speech recognition (`SpeechRecognizer.createOnDeviceSpeechRecognizer` on Android 13+, `EXTRA_PREFER_OFFLINE` on older releases) and offline `TextToSpeech` with push-to-talk, hands-free mode, mute, and stop controls.
  - **Runtime parameters:** File import, temperature, context window, CPU thread count, and speech rate live in a bottom sheet.

- **Local Peer Network (`transport/`, `mesh/`)**
  - **LAN / Hotspot (`LanMeshTransport`):** UDP discovery on port `45872` and TCP messaging on port `45873`.
  - **BLE & Long-range BLE (`BleMeshTransport`):** Standard BLE 1M and optional BLE 5+ Coded PHY (`PHY_LE_CODED`).
  - **Bluetooth Classic (`BtClassicMeshTransport`):** RFCOMM/SPP sockets for nearby paired devices.
  - **Wi-Fi Direct (`WifiP2pMeshTransport`):** Peer discovery and group hosting without a router.
  - **Adaptive routing (`MeshRouter`):** Shortest-latency path selection and automatic rerouting when a relay drops.

- **Encryption & Audio Fallback (`crypto/`, `audio/`)**
  - **AES-128-CBC (`TacticalCrypto`):** Random 16-byte IV per packet (`AETHER_AES128_V1`) with live hex and decrypted JSON inspection.
  - **Audio FSK (`AcousticFskModem`):** Synthesizes 62.5 bps FSK audio tones (`1.2/2.2 kHz` or `6.8/8.2 kHz`) and ITU Morse sequences via `AudioTrack`.

## Project Structure

- `app/src/main/java/com/example/MainActivity.kt` — App entry point
- `app/src/main/java/com/example/viewmodel/WrenViewModel.kt` — `AetherViewModel` managing local inference, voice, and network state
- `app/src/main/java/com/example/ai/` — `OfflineAiEngine`, `OfflineVoiceEngine`, `AetherDatabase`
- `app/src/main/java/com/example/mesh/` — `MeshCoordinator`, `MeshRouter`, `MeshModels`
- `app/src/main/java/com/example/transport/` — LAN, BLE, Bluetooth Classic, Wi-Fi Direct transports
- `app/src/main/java/com/example/ui/` — Material 3 screens (`AssistantScreen`, `MeshRadarScreen`, `TelemetryAndPinsScreen`, `AcousticModemScreen`)
- `website/` — Companion static page and interactive browser labs

## Testing

Run local unit and Robolectric tests:

```bash
./gradlew :app:testDebugUnitTest
```

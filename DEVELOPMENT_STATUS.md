# BlueLink — Master Antigravity Development Status & Architecture Report

## Project Identity
- **Application Name**: BlueLink
- **Package Name**: `com.bluelink.voice`
- **Developer**: Babu Lal Mandal (`madhukarbabulal5@gmail.com`)
- **Version**: 1.2 (Version Code 2)
- **Target SDK**: 36 (Android 16 / Latest)
- **Min SDK**: 29 (Android 10)
- **Production Artifact**: Android App Bundle (`app/build/outputs/bundle/release/app-release.aab` — 3.29 MB)
- **Language**: Kotlin 2.3.20
- **UI Framework**: Jetpack Compose (Material 3 with Dynamic Light/Dark Themes)
- **Architecture**: MVVM + Clean Architecture + StateFlow
- **Transport**: Bluetooth Classic RFCOMM (100% offline, zero internet/cellular/server dependencies)
- **Audio Codec**: Pure Kotlin/Java Opus (RFC 6716, Concentus, 16 kHz VoIP, 20ms frames, configurable 12–24 kbps)
- **Security & Encryption**: Authenticated End-to-End Encryption (ECDH Curve secp256r1, HKDF-SHA-256 key derivation, AES-256-GCM with AAD binding, monotonic sequence counters, sliding-window anti-replay filter, Short Authentication String (SAS) 6-digit & 32-hex fingerprint verification)

---

## Master Development Plan Execution Status

| Phase | Specification | Status | Verification & Deliverables |
|---|---|---|---|
| **Prompt 1** | Foundation & Project Setup: Package structure, MVVM + Clean Architecture, Navigation Compose, M3 Theme | ✅ Completed | Clean module structure (`ui`, `domain`, `data`, `bluetooth`, `protocol`, `security`, `audio`, `calling`, `service`, `permissions`, `common`) |
| **Prompt 2** | Bluetooth Connectivity Engine: BluetoothAdapter, discovery, pairing, server/client sockets, RFCOMM UUID, ReconnectionManager | ✅ Completed | Fixed `startDiscovery` with `neverForLocation` flag, auto-retry on busy adapter, Receiver export flag |
| **Prompt 3** | Device Identity & Encryption: Persistent identity key pair, Android Keystore, ECDH key exchange, HKDF-SHA256, AES-256-GCM, SAS Fingerprints | ✅ Completed | Fully verified mutual key exchange, AAD tamper protection, and anti-replay window |
| **Prompt 4** | Communication Protocol: Binary framed packets, PacketCodec, PacketReader with resync, PacketWriter with priority queue & backpressure | ✅ Completed | Control packets prioritize over audio, bounded audio queue prevents latency buildup |
| **Prompt 5** | Voice Engine: Concentus Opus encoder/decoder, AudioRecord/AudioTrack, hardware AEC/NS/AGC, Full-Duplex & Push-To-Talk | ✅ Completed | Low-latency 20ms VoIP audio capture and playback with jitter buffer |
| **Prompt 6** | Calling System: 9-state machine, CallController, PushToTalkController, mode negotiation, resource cleanup | ✅ Completed | Explicit state transitions: `DISCONNECTED`, `CONNECTED`, `IDLE`, `INCOMING`, `OUTGOING`, `NEGOTIATING`, `ACTIVE`, `ENDING`, `RECONNECTING` |
| **Prompt 7** | UI & Background Operation: Modern M3 UI (5-tab navigation: Home, Nearby, Paired, Security, Settings), PTT hold-to-talk, Foreground Service | ✅ Completed | Active call screen with animated waveform visualizers, timer, hold-to-talk button, and `VoiceCallService` |
| **Prompt 8** | Final Testing & Production Release: Unit tests, error handling, clean APK compilation | ✅ Completed | 23 passed unit tests (`:app:testDebugUnitTest`), successful APK build (`app-debug.apk`) |

---

## Architectural & Package Breakdown

```
com.bluelink.voice/
├── audio/
│   ├── AudioPlayer.kt           # AudioTrack STREAM_VOICE_CALL mode with bounded jitter queue & RMS calculation
│   ├── AudioRecorder.kt         # AudioRecord with hardware AcousticEchoCanceler, NoiseSuppressor & AGC
│   ├── AudioRouteManager.kt     # Dynamic routing between speakerphone and handset earpiece
│   └── OpusCodec.kt             # Concentus RFC 6716 encoder & decoder with Packet Loss Concealment (PLC)
├── bluetooth/
│   ├── BluetoothClient.kt       # Outgoing RFCOMM client connection with fallback reflection socket
│   ├── BluetoothConnection.kt   # Socket worker, heartbeat sender, and watchdog timer
│   ├── BluetoothController.kt   # Discovery, broadcast receiver, pairing lifecycle, StateFlow states
│   ├── BluetoothServer.kt       # RFCOMM server listening loop (listenUsingRfcommWithServiceRecord)
│   ├── ProtocolFraming.kt       # Magic-byte streaming protocol framer
│   ├── ProtocolMessage.kt       # Binary message definitions (HELLO, CALL_*, PTT_*, AUTH_*, AUDIO_FRAME)
│   └── ReconnectionManager.kt   # Exponential backoff auto-reconnector on unexpected connection drops
├── calling/
│   ├── CallController.kt        # State machine manager enforcing valid 9-state transitions
│   ├── CallModels.kt            # CallMode (FullDuplex / PTT), PttState, CallSessionState definitions
│   └── PushToTalkController.kt  # Floor control and speaking token arbiter
├── common/
│   ├── Constants.kt             # Application UUID, magic bytes, audio parameters (16kHz, 20ms, 640 bytes)
│   └── Models.kt                # Device models, call statistics, connection states
├── data/
│   └── BluetoothDeviceRepository.kt # Clean architecture repository exposing reactive flows
├── domain/
│   └── CallManager.kt           # Master call orchestrator bridging network, audio, and UI
├── permissions/
│   └── PermissionManager.kt     # Dynamic runtime permission handling across Android API 29 through 36
├── protocol/
│   ├── MessageType.kt           # Protocol message opcodes
│   ├── Packet.kt                # Wire packet format with 22-byte header & 20-byte AAD binding
│   ├── PacketCodec.kt           # High-speed binary encoder and decoder
│   ├── PacketReader.kt          # Stream parser with automatic magic-byte resynchronization
│   ├── PacketWriter.kt          # Serialized socket writer with priority queues & audio backpressure
│   └── SessionManager.kt        # Cryptographic handshake, session cipher, and identity approval
├── security/
│   ├── AuthorizedDeviceStorage.kt # SharedPreferences storage for trusted device identities
│   ├── DeviceIdentity.kt        # Persistent EC P-256 identity key & SAS fingerprint derivation
│   ├── HKDF.kt                  # RFC 5869 HMAC-SHA-256 extract-and-expand key derivation function
│   ├── KeyExchange.kt           # Ephemeral ECDH key agreement deriving symmetric session keys
│   ├── ReplayProtectionWindow.kt # 64-packet sliding window anti-replay filter
│   └── SessionCipher.kt         # AES-256-GCM authenticated cipher with deterministic IV and AAD
├── service/
│   └── VoiceCallService.kt      # Foreground service (microphone|connectedDevice) with notification actions
└── ui/
    ├── components/
    │   ├── AudioVisualizer.kt   # Animated multi-bar waveform component
    │   └── DeviceItem.kt        # Material 3 device card with Call, Connect, and Pair affordances
    ├── screens/
    │   ├── ActiveCallScreen.kt  # In-call interface: duration timer, dual visualizers, PTT button, controls
    │   ├── HomeScreen.kt        # Main dashboard with 5-tab NavigationBar
    │   ├── IncomingCallDialog.kt # Full-screen incoming call alert with Accept / Reject actions
    │   ├── NearbyDevicesScreen.kt # Device discovery scanner with RSSI and discoverability toggle
    │   ├── OutgoingCallScreen.kt # Outgoing call ringing screen with Cancel action
    │   ├── PairedDevicesScreen.kt # Bonded devices screen with fast reconnect
    │   ├── PairingVerificationScreen.kt # SAS 6-digit & 32-hex fingerprint verification interface
    │   └── SettingsScreen.kt    # Bitrate selection, Full-Duplex/PTT switch, auto-reconnect, authorized devices
    ├── theme/
    │   ├── Color.kt             # Material 3 dark & light palette
    │   ├── Theme.kt             # Material 3 theme configuration
    │   └── Type.kt              # Typography styles
    └── viewmodel/
        └── VoiceCallViewModel.kt # Reactive UI ViewModel exposing StateFlow properties and actions
```

---

## Wire Protocol & Cryptographic Specifications

### 1. Packet Wire Framing (22-Byte Header)
```
[Byte 0..1]   Magic Bytes (0x42, 0x4C) -> 'B', 'L'
[Byte 2]      Protocol Version (0x01)
[Byte 3]      Message Type (Byte)
[Byte 4..11]  Session ID (Long, 8 bytes, big-endian)
[Byte 12..19] Sequence Number (Long, 8 bytes, monotonically increasing)
[Byte 20..21] Payload Length (Short, 2 bytes, unsigned 0..4096)
[Byte 22..N]  Payload Bytes (AES-256-GCM Ciphertext + 16-byte Authentication Tag)
```

### 2. Authenticated Additional Data (AAD)
The first 20 bytes of the header (`Magic` + `Version` + `Type` + `SessionId` + `SequenceNumber`) are supplied directly to `cipher.updateAAD()` before encryption and decryption. This mathematically guarantees that headers cannot be forged, altered, or transplanted between packets.

### 3. Mutual Authentication & SAS Verification
- **Key Exchange**: Ephemeral ECDH over NIST P-256 (`secp256r1`).
- **Session Key Derivation**: HKDF-SHA-256 expands shared secret into independent 256-bit Tx/Rx AES-GCM keys and session salt.
- **Verification Fingerprint**: SHA-256 digest of both sorted public keys produces:
  - 6-digit verbal SAS code (e.g. `482 193`)
  - 32-hexadecimal formatted fingerprint (e.g. `E3B0-C442-98FC-1C14-9AFB-F4C8-996F-B924`)
- **Anti-Replay Filter**: 64-packet bitmask sliding window rejects retransmitted or replayed packets.

---

## Test Verification Summary
All unit test suites executed and passed cleanly:
```
:app:testDebugUnitTest
- CryptoTest: Key exchange, AES-GCM, AAD tamper detection, anti-replay, SAS fingerprint -> PASSED
- PacketProtocolTest: Packet serialization, empty payload, stream resync recovery -> PASSED
- CallStateMachineTest: 9-state transitions, PTT floor control, call rejection -> PASSED
- OpusCodecTest: 16kHz audio encoding, decoding, PLC -> PASSED
- ProtocolTest: Binary protocol framing -> PASSED
- CallStateTest: State flow verification -> PASSED
- MainScreenViewModelTest: ViewModel initialization -> PASSED

Total: 23 passed, 0 skipped, 0 failed.
Debug APK: app/build/outputs/apk/debug/app-debug.apk
Release APK: app/build/outputs/apk/release/app-release-unsigned.apk (2.57 MB)
Production Play Store Bundle: app/build/outputs/bundle/release/app-release.aab (3.29 MB)
R8 Optimization: Enabled (73% size reduction, full symbol obfuscation, Concentus & Serialization keep rules)
```

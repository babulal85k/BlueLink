# BlueLink — Master Antigravity Development Status & Architecture Report

## Project Identity
- **Application Name**: BlueLink
- **Package Name**: `com.bluelink.voice`
- **Developer**: Babu Lal Mandal (`madhukarbabulal5@gmail.com`)
- **Version**: 1.3 (Version Code 3)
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

---

## Find Friends & Family Module (v2.0 Extension)

Added an offline friend and family finding subsystem integrated into the `FIND` bottom navigation destination and seamlessly switchable during active voice/PTT calls without opening a second RFCOMM connection:

- **Security & Wire Protocol**:
  - `security/SecureLocationPacket.kt`: AES-256-GCM authenticated location envelopes with AAD binding, replay protection, and ECDH + DeviceIdentity key bundle framing over the existing RFCOMM link (`MessageType` `0x30`–`0x37`, including `FIND_DEVICE_INFO` and `FIND_RING_ALERT`).
  - `security/BlueLinkDeviceAdminReceiver.kt`: Android Device Admin receiver (`device_admin_policies.xml`) and `PermissionManager` support for Device Admin activation/deactivation, background battery optimization exemption (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), and overlay permissions.
- **Offline Location, Mutual Trust Auto-Share, Distance & Bearing**:
  - `location/LocationProvider.kt`, `location/LocationTracker.kt`, `location/LocationExchange.kt`, `location/DistanceCalculator.kt`, `location/BearingCalculator.kt`: Satellite `LocationManager` (`GPS_PROVIDER`) tracking, Haversine distance & combined uncertainty, initial/destination bearing, timestamp validation, stale-fix detection, mutual-verification auto-share once both devices verify & trust each other (`AuthorizedDevice.findAutoShareEnabled`), encrypted `DeviceInfoPayload` telemetry (battery %, charging state, GPS/permission/compass/admin status), and volatile-only in-memory location storage cleared immediately upon stop.
- **Sensor-Fused Compass & UI**:
  - `compass/OrientationProvider.kt`, `compass/CompassManager.kt`, `compass/NavigationArrow.kt`: `TYPE_ROTATION_VECTOR` / accelerometer-magnetometer azimuth with display-rotation remapping, geomagnetic declination correction, circular low-pass smoothing, calibration guidance, and animated directional arrow.
- **Proximity, BLE RSSI & Audible Alerts**:
  - `proximity/BluetoothRssiMonitor.kt`, `proximity/BleProximityScanner.kt`, `proximity/SignalAnalyzer.kt`, `proximity/ProximityAlertManager.kt`, `proximity/ProximityManager.kt`: RFCOMM link stability monitor, duty-cycled rotating-token BLE RSSI scanner/advertiser (throttled during voice calls), EMA trend smoothing, accuracy-gated hysteresis proximity alerts, and `playRingBeaconAlert()` remote device finder ring/vibration beacon.
- **Background Service & UI**:
  - `service/FindLocationService.kt`: Foreground service (`location|connectedDevice`) active only during live location sharing with permission-revocation & disconnect handling.
  - `find/FindState.kt`, `find/FindRepository.kt`, `find/FindViewModel.kt`, `find/FindScreen.kt`: Premium dark-mode Find dashboard with Mutual Trust status, Friend Device Telemetry & Ring/Ping button, Device Admin & System Permissions center, emergency contact shortcut, alert/battery settings, and bottom-bar integration.
- **Offline Street Map & Map Package Management (MapLibre Native OpenGL ES)**:
  - `core/map/OfflineMapModels.kt`: `MapDisplayMode` (`RADAR`, `STREET`, `HYBRID`), `OfflineMapFormat`, `MapBounds`, `OfflineMapPackage`, `OfflineMapCoverageStatus`, `OfflineMapMetadataParser` (bounds CSV, OpenMapTiles `vector_layers`, PMTiles v3 header parsing, default mode resolution, bounds coverage evaluation).
  - `app/find/OfflineFindMap.kt`: Preserved 100% offline WGS-84 vector radar map (`Radar` mode).
  - `app/find/map/OfflineMapRepository.kt`: Local storage in `filesDir/offline_maps/`, SAF streaming import with progress, SQLite `.mbtiles` and `.pmtiles` v3 validation, package verification, replacement, deletion, and `StatFs` storage usage reporting.
  - `app/find/map/OfflineStreetMapView.kt`: MapLibre Native OpenGL ES (`org.maplibre.gl:android-sdk-opengl:13.8.0`) offline renderer with `ConnectivityReceiver.setConnected(false)`, dark-mode vector/raster OSM styling, geodesic GPS accuracy circles, proximity alert boundary, distance line, heading-rotated direction cone, pinch/pan/zoom/recenter/follow-me/heading-up/fit-both controls, dynamic scale bar, coverage warnings, and OSM ODbL attribution.
  - `app/find/map/OfflineMapManagerScreen.kt`: Offline Map Packages management screen with storage usage, area coverage indicator, SAF import progress, verify/update/delete controls, and OpenStreetMap licensing information.

---

## Encrypted Offline Chat & Optimized Camera Media Sharing

- **Encrypted Chat & Chunked Media Protocol (`:core`)**:
  - `bluetooth/ProtocolMessage.kt`, `security/SecureLocationPacket.kt`, `location/LocationExchange.kt`, `bluetooth/BluetoothController.kt`: Added FIFO-ordered encrypted message types (`CHAT_TEXT` `0x38`, `CHAT_MEDIA_META` `0x39`, `CHAT_MEDIA_CHUNK` `0x3A`, `CHAT_MEDIA_ACK` `0x3B`) over the active ECDH P-256 + AES-256-GCM RFCOMM session.
  - `chat/ChatModels.kt`, `chat/ChatCodec.kt`, `chat/ChatTransport.kt`, `chat/ChatRepository.kt`: Chunked media framing (3,072-byte chunks within `MAX_PAYLOAD_SIZE = 4096`), call-aware chunk pacing, SHA-256 verification on reassembly, delivery ACKs, unread badges, and local persistence (`filesDir/bluelink_chat/`).
- **CameraX Capture & Media Optimizer (`:app`)**:
  - `chat/MediaOptimizer.kt`: EXIF-normalized aspect-preserving photo downscaling + WebP compression across `Compact` (720px), `Balanced` (1080px), and `HD` (1440px) presets with byte-reduction & BT transfer-time estimates, plus MP4 metadata/SHA-256 inspection.
  - `chat/CameraCaptureScreen.kt`: CameraX `1.7.0` (`CameraXViewfinder`, `ImageCapture`, `VideoCapture<Recorder>` with `Quality.SD` / 650 kbps bitrate and 15-second cap) plus post-capture optimization preview & caption sheet.
  - `chat/ChatViewModel.kt`, `chat/ChatScreen.kt`, `HomeScreen.kt`, `ActiveCallScreen.kt`, `Navigation.kt`: Dark-themed encrypted chat screen with zoomable image viewer, playable video clip viewer, gallery photo optimizer (`PickVisualMedia`), unread badge in `HomeScreen` top bar/dashboard, and quick `"Chat & Photo"` access during active calls.
  - Unit tests verified: `:core:testDebugUnitTest` (42 passed), `:app:testDebugUnitTest` (2 passed), `:app:assembleDebug`, and `:wear:assembleDebug`.

### Live Offline Video Calling (Added)
- **Video Protocol & Low-Latency Frame Pipeline (`:core`)**:
  - `bluetooth/ProtocolMessage.kt`: Added `VIDEO_CALL_REQUEST` (`0x40`), `VIDEO_CALL_TOGGLE` (`0x41`), and `VIDEO_FRAME` (`0x42`) with `12`-byte header (`frameId`, `chunkIndex`, `totalChunks`, `width`, `height`, `rotationDegrees`) and `3,400`-byte max chunks inside `MAX_PAYLOAD_SIZE = 4096`.
  - `video/VideoFrameAssembler.kt`: Single-chunk fast path and newest-frame-wins chunk reassembly so dropped packets never accumulate playback lag.
  - `common/Models.kt`, `domain/CallManager.kt`, `ui/viewmodel/VoiceCallViewModel.kt`, `service/IncomingCallNotifier.kt`, `service/VoiceCallService.kt`: Added direct video call initiation, mid-call voice <-> video upgrade/downgrade, front/back camera switching, congestion drop guard (`AtomicBoolean`) protecting 16 kHz Opus voice bandwidth, rolling remote FPS calculation, and video call notifications.
- **CameraX Capture & Video Call UI (`:app`)**:
  - `video/BluetoothVideoStreamer.kt`: `LocalVideoCameraPreview` (`CameraXViewfinder` + `ImageAnalysis` `STRATEGY_KEEP_ONLY_LATEST` `YUV_420_888` at `320x240`) with `AdaptiveVideoFrameEncoder` (JPEG quality `32..54`, dynamic frame interval `135..220ms`) and `decodeRemoteVideoBitmap`.
  - `ui/components/DeviceItem.kt`, `HomeScreen.kt`, `NearbyDevicesScreen.kt`, `PairedDevicesScreen.kt`: Added cyan Video Call action alongside Voice Call on device cards.
  - `ui/screens/OutgoingCallScreen.kt`, `IncomingCallDialog.kt`, `ActiveCallScreen.kt`, `Navigation.kt`: Added video call headers/indicators, full-bleed remote video stage with live FPS badge, draggable-style top-right local CameraX PiP preview (tap to flip camera), runtime `CAMERA` permission handling, and bottom-bar Video On/Off + Switch Camera controls while preserving voice, PTT, Find, Chat, and Wear OS compatibility.
  - Unit tests verified: `:core:testDebugUnitTest` (47 passed), `:app:testDebugUnitTest` (2 passed), `:wear:testDebugUnitTest` (2 passed), `:app:assembleDebug`, and `:wear:assembleDebug`.



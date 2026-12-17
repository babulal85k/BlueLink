# BlueLink — Offline Peer-to-Peer Voice, Video, Chat & Find for Android & Wear OS

<p align="center">
  <img src="app/src/main/res/drawable/ic_bluelink_logo.xml" width="96" height="96" alt="BlueLink Logo" />
</p>

<p align="center">
  <strong>Direct, peer-to-peer encrypted voice calling, video calling, chat with optimized media sharing, and offline friend finding over Bluetooth Classic RFCOMM &amp; BLE.</strong><br>
  <em>Zero cellular data. Zero Wi-Fi. Zero internet. Zero cloud servers.</em>
</p>

---

## Overview

**BlueLink** is a multi-module Android and Wear OS application (`:core`, `:app`, `:wear`) enabling direct, private, real-time peer-to-peer communication between nearby trusted devices completely offline. Built with Kotlin, Jetpack Compose (Material 3 & Wear Compose Material 3), Navigation 3, CameraX, MapLibre Native, and StateFlow MVVM architecture, BlueLink delivers encrypted communication without accounts, servers, or internet access.

---

## Key Features

### 1. Offline Voice Calling & Walkie-Talkie
- **100% Peer-to-Peer RFCOMM**: Direct encrypted voice transport over Bluetooth Classic without mobile data, Wi-Fi, or cloud relays.
- **Dual Modes**:
  - **Full-Duplex**: Simultaneous two-way conversational voice calling.
  - **Push-To-Talk (PTT)**: Half-duplex walkie-talkie mode with floor control arbitration and hold-to-speak controls.
- **Concentus Opus Audio Codec**: Pure Kotlin/Java RFC 6716 implementation running at 16 kHz VoIP (20 ms frames, configurable 12–24 kbps) with Packet Loss Concealment (PLC).
- **Hardware Audio Processing**: Platform `AcousticEchoCanceler`, `NoiseSuppressor`, `AutomaticGainControl`, earpiece/speaker routing, and `VoiceCallService` foreground lifecycle support.

### 2. Live Offline Video Calling (Mobile)
- **Low-Latency CameraX Pipeline**: Captures `YUV_420_888` frames (`320×240`) via `CameraXViewfinder` + `ImageAnalysis` (`STRATEGY_KEEP_ONLY_LATEST`) with adaptive JPEG encoding (`135–220 ms` cadence) and newest-frame-wins chunk reassembly.
- **Voice-First Congestion Guard**: Automatically yields video frame transmission whenever audio/control queues spike so 16 kHz Opus voice stays crisp.
- **Interactive Controls**: Full-bleed remote video stage with live FPS badge, local picture-in-picture preview, tap-to-flip front/back camera, and seamless mid-call upgrade/downgrade between voice and video.

### 3. Encrypted Offline Chat & Optimized Media Sharing
- **Encrypted Text & Chunked Media**: Transmits FIFO-ordered chat messages (`CHAT_TEXT`, `CHAT_MEDIA_META`, `CHAT_MEDIA_CHUNK`, `CHAT_MEDIA_ACK`) over the active AES-256-GCM RFCOMM link with SHA-256 integrity checks and delivery ACKs.
- **On-Device Media Optimizer**: EXIF-normalized photo downscaling and WebP compression across `Compact` (`720 px`), `Balanced` (`1080 px`), and `HD` (`1440 px`) presets with Bluetooth transfer-time estimates, plus CameraX photo and 15-second SD MP4 clip capture and gallery photo import.
- **Private Local Storage**: Chat history and received media are stored strictly in private app storage (`filesDir/bluelink_chat/`) and can be cleared per conversation.

### 4. Find Friends & Family + Offline Street Map
- **GPS + Sensor Compass**: Reads satellite GPS offline via `LocationManager` (`GPS_PROVIDER`) to compute Haversine distance, accuracy bounds, initial bearing, and tilt/declination-compensated azimuth.
- **Three Map Modes**:
  - **Radar**: Built-in offline WGS-84 vector radar showing relative position, distance rings, bearing arrow, accuracy circles, and proximity boundary.
  - **Street**: Offline street map rendered locally via **MapLibre Native OpenGL ES** (`ConnectivityReceiver.setConnected(false)`).
  - **Hybrid**: Offline street map overlaid with live user/friend markers, heading cone, accuracy circles, distance line, stale-location warnings, and proximity alert boundary (defaults to Hybrid when map data covers the area; falls back to Radar otherwise).
- **Offline Map Package Manager**: Import, verify, replace, or delete user-supplied OpenStreetMap `.mbtiles` (SQLite) and `.pmtiles` v3 packages from device storage via SAF, with `StatFs` storage metrics, area-coverage checks, and OpenStreetMap ODbL attribution.
- **BLE Proximity & Ring Beacon**: Duty-cycled rotating-token BLE RSSI monitoring with EMA smoothing, proximity alerts, remote ring/ping alert, and instant **Stop Sharing** controls. Location coordinates stay volatile in memory only.

### 5. Wear OS Companion App (`:wear`)
- Standalone Wear Compose Material 3 app sharing `:core` protocol, security, audio, chat, and Find logic:
  - Paired & nearby device discovery, incoming/outgoing/active voice & PTT call screens.
  - Encrypted chat view with quick replies.
  - Dedicated Wear Find radar/compass screen with prominent foreground location disclosure.
  - SAS security verification and codec/auto-reconnect settings.

### 6. Authenticated End-to-End Encryption
- **Key Agreement**: Ephemeral Elliptic Curve Diffie-Hellman (ECDH over NIST P-256 / `secp256r1`).
- **Key Derivation**: RFC 5869 HKDF-SHA-256 deriving independent 256-bit Tx/Rx AES keys.
- **Cipher & AAD Binding**: AES-256-GCM with the 20-byte packet header prefix bound as Additional Authenticated Data (AAD).
- **Anti-Replay Protection**: 64-packet sliding window bitmask filter.
- **Mutual Verification**: Short Authentication String (SAS) 6-digit verbal code and 32-hex fingerprint verification backed by persistent device identity keys.

---

## Wire Protocol Framing

Every packet transmitted over RFCOMM uses a 22-byte binary header:

```
+---------------+---------------+---------------+---------------+
| Magic (0x42)  | Magic (0x4C)  | Version (0x01)| Message Type  | (Bytes 0-3)
+---------------+---------------+---------------+---------------+
|                       Session ID (8 bytes)                    | (Bytes 4-11)
+---------------+---------------+---------------+---------------+
|                     Sequence Number (8 bytes)                 | (Bytes 12-19)
+---------------+---------------+---------------+---------------+
|     Payload Length (2 bytes)  |   Encrypted Payload Bytes...  | (Bytes 20-N)
+---------------+---------------+---------------+---------------+
```

- Control packets preempt audio/chat/video queues in `PacketWriter` with bounded backpressure.
- Video frames use a 12-byte chunk header (`frameId`, `chunkIndex`, `totalChunks`, `width`, `height`, `rotationDegrees`) within `MAX_PAYLOAD_SIZE = 4096`.

---

## Multi-Module Architecture

BlueLink is organized into three Gradle modules following **MVVM + Clean Architecture**:

```
BlueLink/
├── core/                               # Shared Android Library (com.bluelink.voice.core)
│   └── src/main/kotlin/com/bluelink/voice/
│       ├── audio/                      # OpusCodec (Concentus), AudioRecorder, AudioPlayer, AudioRouteManager
│       ├── bluetooth/                  # BluetoothController, Client/Server RFCOMM, ProtocolFraming, ReconnectionManager
│       ├── calling/                    # 9-state CallController, CallModels, PushToTalkController
│       ├── chat/                       # ChatCodec, ChatModels, ChatTransport, ChatRepository
│       ├── common/                     # Constants, shared Models, BlueLinkAppProvider
│       ├── compass/                    # CompassManager, OrientationProvider
│       ├── data/                       # BluetoothDeviceRepository, DataRepository
│       ├── domain/                     # CallManager coordinator
│       ├── find/                       # FindRepository, FindState, FindViewModel
│       ├── location/                   # LocationProvider, LocationTracker, LocationExchange, Distance/Bearing calculators
│       ├── map/                        # OfflineMapModels, MBTiles/PMTiles metadata parser & coverage checks
│       ├── permissions/                # Runtime permission checks (API 29–36)
│       ├── protocol/                   # Packet, PacketCodec, PacketReader, PacketWriter, SessionManager
│       ├── proximity/                  # BleProximityScanner, BluetoothRssiMonitor, SignalAnalyzer, ProximityAlertManager
│       ├── security/                   # DeviceIdentity, KeyExchange, HKDF, SessionCipher, SecureLocationPacket, ReplayProtectionWindow
│       ├── service/                    # VoiceCallService, BluetoothServerService, FindLocationService, IncomingCallNotifier, Receivers
│       ├── ui/viewmodel/               # Shared VoiceCallViewModel
│       └── video/                      # VideoFrameAssembler
├── app/                                # Phone & Tablet Application (com.bluelink.voice, v2.1 / versionCode 5)
│   └── src/main/kotlin/com/bluelink/voice/
│       ├── chat/                       # ChatScreen, ChatViewModel, CameraCaptureScreen, MediaOptimizer
│       ├── compass/                    # NavigationArrow composable
│       ├── find/                       # FindScreen, OfflineFindMap, map/ (OfflineStreetMapView, OfflineMapManagerScreen, OfflineMapRepository)
│       ├── video/                      # BluetoothVideoStreamer (CameraX + adaptive encoder)
│       └── ui/                         # Navigation3 graph, Material 3 theme, Home/Devices/Call/Security/Settings screens
└── wear/                               # Wear OS Application (com.bluelink.voice, v2.1-wear / versionCode 1006)
    └── src/main/kotlin/com/bluelink/voice/wear/
        ├── navigation/                 # WearNavigation3 routes & graph
        ├── screens/                    # WearHome, WearCallScreens, WearChat, WearFind, WearDevices, WearSecurity, WearSettings
        ├── theme/                      # Wear Compose Material 3 theme
        └── viewmodel/                  # WearChatViewModel
```

---

## Requirements

- **Android Studio**: Ladybug / Meerkat / Narwhal or newer (AGP `9.5.3`)
- **JDK**: Java 17 toolchain
- **Kotlin**: `2.3.20`
- **Minimum SDK**: Android 10 (API 29)
- **Target SDK**: Android 17 (API 37) / Compile SDK 37

---

## Building & Testing

### 1. Clone the Repository
```bash
git clone https://github.com/babulal85k/BlueLink.git
cd BlueLink
```

### 2. Run Unit Tests
```bash
./gradlew testDebugUnitTest
```

### 3. Build Debug APKs (Phone + Wear OS)
```bash
./gradlew assembleDebug
```
- Phone APK: `app/build/outputs/apk/debug/app-debug.apk`
- Wear APK: `wear/build/outputs/apk/debug/wear-debug.apk`

### 4. Release Signing & Play Store Bundles (AAB)
Release builds in [app/build.gradle.kts](app/build.gradle.kts) and [wear/build.gradle.kts](wear/build.gradle.kts) read signing credentials from a git-ignored `keystore.properties` file at the repository root:

```properties
storeFile=/absolute/path/to/upload-keystore.jks
storePassword=your-store-password
keyAlias=your-key-alias
keyPassword=your-key-password
```

Never commit `keystore.properties` or `.jks`/`.keystore`/`.p12` files to version control.

Build signed release bundles:
```bash
./gradlew :app:bundleRelease :wear:bundleRelease
```
- Phone AAB: `app/build/outputs/bundle/release/app-release.aab`
- Wear AAB: `wear/build/outputs/bundle/release/wear-release.aab`

---

## Privacy & Open-Source Attribution

- **Privacy Policy**: [PRIVACY_POLICY.md](PRIVACY_POLICY.md) | [docs/index.html](docs/index.html)
- **Zero Telemetry**: BlueLink declares no `INTERNET` permission in production manifests and collects no analytics, accounts, or server logs.
- **Map Data Attribution**: Offline street maps imported by users from OpenStreetMap sources are rendered locally with attribution to **© OpenStreetMap contributors** (ODbL).

---

## Author & Developer

- **Babu Lal Mandal**
- Email: [madhukarbabulal5@gmail.com](mailto:madhukarbabulal5@gmail.com)
- GitHub: [@babulal85k](https://github.com/babulal85k)

---

## License

```
Copyright (c) 2026 Babu Lal Mandal. All rights reserved.
```

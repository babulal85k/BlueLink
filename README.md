# BlueLink — Offline Bluetooth Voice Calling & Walkie-Talkie for Android

<p align="center">
  <img src="app/src/main/res/drawable/ic_bluelink_logo.xml" width="96" height="96" alt="BlueLink Logo" />
</p>

<p align="center">
  <strong>Direct, peer-to-peer encrypted voice calling between two Android devices over Bluetooth Classic RFCOMM.</strong><br>
  <em>Zero cellular data. Zero Wi-Fi. Zero internet. Zero cloud servers.</em>
</p>

---

## Overview

**BlueLink** is a production-quality Android application that enables direct, real-time, two-way voice communication between two Android devices entirely offline. Built on modern Android architecture (MVVM, Jetpack Compose, Kotlin Coroutines, and Clean Architecture), BlueLink delivers low-latency HD voice with authenticated end-to-end encryption.

## Key Features

- **100% Offline Communication**: Operates entirely over Bluetooth Classic RFCOMM. No mobile data, Wi-Fi, or internet connection required.
- **Dual Voice Modes**:
  - **Full-Duplex**: Simultaneous two-way conversational voice.
  - **Push-To-Talk (PTT)**: Half-duplex walkie-talkie mode with floor arbitration and "Hold to Speak" button.
- **Concentus Opus Audio Codec**: Pure Kotlin/Java RFC 6716 implementation operating at 16 kHz VoIP (20ms frames, 20 kbps) with Packet Loss Concealment (PLC).
- **Hardware Audio Processing**: Hardware-accelerated `AcousticEchoCanceler`, `NoiseSuppressor`, and `AutomaticGainControl`.
- **Authenticated End-to-End Encryption**:
  - **Key Agreement**: Ephemeral Elliptic Curve Diffie-Hellman (ECDH over NIST P-256 / `secp256r1`).
  - **Key Derivation**: RFC 5869 HKDF-SHA-256 generating independent 256-bit Tx/Rx session keys.
  - **Cipher**: AES-256-GCM with Additional Authenticated Data (AAD) bound to the packet header.
  - **Anti-Replay Protection**: 64-packet sliding window bitmask filter.
  - **Mutual Identity Verification**: Short Authentication String (SAS) with 6-digit verbal code and 32-hex fingerprint verification.
- **Framed Protocol Engine**: Binary framed streaming protocol over RFCOMM with priority scheduling (control packets preempt audio) and backpressure management.
- **Foreground Service**: Android lifecycle integration with `VoiceCallService` (`microphone|connectedDevice`), lock-screen notification controls, and partial wake-lock.
- **Modern Jetpack Compose UI**: Material 3 interface with dynamic dark/light themes, animated waveform visualizers, device scanner, and comprehensive diagnostics.

---

## Architecture & Project Structure

BlueLink follows **Clean Architecture + MVVM** principles:

```
com.bluelink.voice/
├── audio/          # Concentus Opus codec, AudioRecord, AudioTrack, AEC/NS, AudioRouteManager
├── bluetooth/      # Sockets (Server/Client), RFCOMM manager, ReconnectionManager
├── calling/        # 9-state machine, CallController, PushToTalkController
├── common/         # Constants, state models, data classes
├── data/           # Repository implementations for Bluetooth devices and authorized keys
├── domain/         # CallManager coordinator, use cases, domain logic
├── permissions/    # Runtime permission handling across Android 10 (API 29) to Android 16 (API 36)
├── protocol/       # Binary Packet, PacketCodec, PacketReader (resync), PacketWriter (priority/backpressure)
├── security/       # ECDH KeyExchange, DeviceIdentity, SessionCipher, SAS Fingerprint, ReplayProtection
├── service/        # VoiceCallService (Foreground service: microphone|connectedDevice)
└── ui/             # Jetpack Compose UI (Screens, Navigation, Components, Theme, ViewModels)
    ├── components/ # DeviceItem, AudioVisualizer, ConnectionStatusBadge
    ├── screens/    # HomeScreen, NearbyDevicesScreen, PairedDevicesScreen, PairingVerificationScreen, ActiveCallScreen, SettingsScreen
    └── viewmodel/  # VoiceCallViewModel
```

---

## Wire Protocol Framing

Every packet transmitted over RFCOMM uses explicit binary framing with a 22-byte header:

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

The 20-byte header prefix is supplied as **Additional Authenticated Data (AAD)** to the AES-256-GCM cipher, mathematically preventing header tampering or sequence hijacking.

---

## Requirements

- **Android Studio**: Android Studio Ladybug / Meerkat or later
- **Minimum SDK**: Android 10 (API Level 29)
- **Target SDK**: Android 16 (API Level 36)
- **Java / Kotlin Toolchain**: JDK 17, Kotlin 2.3.20

---

## Building the Project

### Prerequisites
Clone the repository:
```bash
git clone https://github.com/babulal85k/BlueLink.git
cd BlueLink
```

### Run Unit Tests
```bash
./gradlew testDebugUnitTest
```

### Build Debug APK
```bash
./gradlew assembleDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk`

### Build Production Release Bundle (AAB for Google Play)
```bash
./gradlew bundleRelease
```
Output: `app/build/outputs/bundle/release/app-release.aab`

---

## Author & Developer

- **Babu Lal Mandal**
- Email: [madhukarbabulal5@gmail.com](mailto:madhukarbabulal5@gmail.com)
- GitHub: [@babulal85k](https://github.com/babulal85k)
- **Privacy Policy**: [PRIVACY_POLICY.md](https://github.com/babulal85k/BlueLink/blob/main/PRIVACY_POLICY.md)

---

## License

```
Copyright (c) 2026 Babu Lal Mandal. All rights reserved.
```

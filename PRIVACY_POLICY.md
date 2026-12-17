# Privacy Policy for BlueLink

**Last updated**: December 16, 2026

**BlueLink** ("the Application", "we", "us", or "our") is developed and maintained by **Babu Lal Mandal** ("Developer"). This Privacy Policy describes how the Application handles information on Android phones and Wear OS watches.

---

## 1. Summary: 100% Offline & Zero Server Collection

BlueLink is designed with privacy and security as core architectural principles:
- **No Developer Data Collection**: We do **not** collect, store, log, harvest, or sell personal information, telemetry, or usage analytics.
- **No Cloud Servers**: The Application operates **100% offline**. It has no backend servers, no cloud databases, and no remote infrastructure.
- **No Third-Party Tracking SDKs**: The Application contains zero advertising SDKs, zero analytics trackers, and zero crash-reporting or telemetry SDKs.
- **Peer-to-Peer Bluetooth Only**: Voice calls, video calls, encrypted chat messages/media, and live Find Friends & Family coordinates occur exclusively between user-paired, cryptographically verified Android/Wear OS devices over direct Bluetooth Classic RFCOMM and optional local BLE proximity RSSI.

---

## 2. Permissions & How They Are Used

The Application requests only the runtime permissions necessary for user-initiated peer-to-peer features:

### A. Microphone (`android.permission.RECORD_AUDIO`) & Audio Settings (`MODIFY_AUDIO_SETTINGS`)
- **Purpose**: Required to capture your voice during active two-way voice/video calls, when holding Push-To-Talk (PTT), or when recording a short video clip in chat.
- **Processing & Storage**: Live call audio is encoded in 20ms frames using Concentus Opus, encrypted with AES-256-GCM, and streamed ephemerally over Bluetooth. Live call audio is **never saved to disk or sent to any server**.

### B. Camera (`android.permission.CAMERA` — Mobile App)
- **Purpose**: Required only when you initiate or enable camera video during a peer-to-peer video call or open the in-app camera to capture a compressed photo or short video clip for encrypted chat.
- **Processing & Storage**: Live video frames are streamed ephemerally over encrypted Bluetooth RFCOMM. Chat photos/videos you choose to send or receive are stored solely in your device's private app storage (`filesDir/bluelink_chat/media/`) until you delete the conversation.

### C. Location (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`)
- **Purpose**: Used **only** for the **Find Friends & Family** feature (and legacy Bluetooth discovery on Android 10–11 where required by the OS). Reads satellite GPS coordinates offline via Android `LocationManager` to calculate distance, bearing, compass direction, and map position relative to a trusted peer.
- **Processing & Storage**: Coordinates are shared **only while live Find sharing is active** with a mutually verified Bluetooth peer over AES-256-GCM encrypted RFCOMM. **No location history is stored on disk**, and coordinates are **never uploaded to any server**.

### D. Bluetooth & Nearby Devices (`BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`)
- **Purpose**: Required to discover nearby BlueLink devices, establish user-approved Bluetooth connections, exchange encrypted voice/video/chat/location packets, and measure optional local BLE RSSI proximity using rotating ephemeral tokens.
- **Location Exemption (`neverForLocation`)**: On Android 12+, `BLUETOOTH_SCAN` declares `android:usesPermissionFlags="neverForLocation"` because Bluetooth scanning itself is used strictly for peer discovery and RSSI distance estimation—not to infer physical geolocation.

### E. Foreground Services & Notifications (`FOREGROUND_SERVICE_MICROPHONE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `FOREGROUND_SERVICE_LOCATION`, `POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT`)
- **Purpose**: Keeps active voice/video calls, active Bluetooth device connections (or user-enabled Auto-Connect sessions), and live Find location sharing running reliably while the screen is off or you switch apps, with persistent user-visible notifications and quick Mute / End Call / Stop Sharing / Disconnect controls. `USE_FULL_SCREEN_INTENT` displays incoming call alerts on the lock screen.

---

## 3. Local Storage & Offline Maps

- **Authorized Peer Keys & Connection Preferences**: Public keys, Bluetooth names of verified devices, and local Auto-Connect / Auto-Reconnect preferences are stored locally in private `SharedPreferences` (`android:allowBackup="false"` disables cloud backup). You can revoke trusted peers or turn off Auto-Connect at any time in Settings or Paired Devices.
- **Encrypted Chat & Media**: Chat messages and shared media clips are stored only on your device in private app storage; you can delete chat history at any time.
- **Offline Street Maps (`.mbtiles`)**: When you import an `.mbtiles` street map package from device storage using the Android document picker, the map file is copied into private app storage and rendered 100% offline with MapLibre Native (`ConnectivityReceiver` disabled). Map data uses OpenStreetMap attribution when OSM-derived packages are loaded.

---

## 4. End-to-End Encryption & Security

All peer-to-peer sessions use authenticated end-to-end encryption:
- **Key Exchange**: Ephemeral Elliptic Curve Diffie-Hellman (ECDH over NIST P-256) establishes fresh session keys per connection.
- **Authenticated Cipher**: Payloads are encrypted using **AES-256-GCM** with Additional Authenticated Data (AAD) and a 64-packet sliding-window anti-replay filter.
- **Mutual Verification**: Users verify 6-digit Short Authentication Strings (SAS) or 32-hex fingerprints to trust a peer.
- **Key Zeroization**: Ephemeral session keys are overwritten with zeros in memory when a session ends.

---

## 5. Children's Privacy

The Application does not collect, solicit, or upload personal information from anyone, including children under the age of 13.

---

## 6. Changes to This Privacy Policy

If we update our Privacy Policy, changes will be posted in this document and reflected in the "Last updated" date at the top of this page.

---

## 7. Contact Information

If you have any questions or feedback regarding this Privacy Policy or BlueLink, please contact:

- **Developer**: Babu Lal Mandal
- **Email**: [madhukarbabulal5@gmail.com](mailto:madhukarbabulal5@gmail.com)
- **GitHub Repository**: [https://github.com/babulal85k/BlueLink](https://github.com/babulal85k/BlueLink)
- **Privacy Policy URL**: [https://github.com/babulal85k/BlueLink/blob/main/PRIVACY_POLICY.md](https://github.com/babulal85k/BlueLink/blob/main/PRIVACY_POLICY.md)

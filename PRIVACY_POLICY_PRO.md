# Privacy Policy for BlueLink Pro

**Last updated**: December 19, 2026  
**Application**: BlueLink Pro (`com.bluelink.voice.pro`)  
**Developer**: Babu Lal Mandal

This Privacy Policy describes how **BlueLink Pro** ("the Application", "we", "us", or "our") handles personal, location, and device data on Android phones and Wear OS watches.

> **Separate from BlueLink Free**: BlueLink Free (`com.bluelink.voice`) is a separate 100% offline application with zero network permissions, zero login, and zero Firebase dependencies (see [BlueLink Free Privacy Policy](PRIVACY_POLICY.md)). Online cloud features and online map tiles described below apply **exclusively to BlueLink Pro** (`com.bluelink.voice.pro`).

---

## 1. Offline-First Architecture & Optional Cloud Features

BlueLink Pro lets you use all core peer-to-peer communication features **completely offline and without signing in**:
- Direct Bluetooth Classic RFCOMM voice calling, live video calling, Push-to-Talk (PTT), multi-peer Bluetooth groups, encrypted chat/media, local verified contacts, local GPS compass/radar, and imported offline `.mbtiles` street maps **never require an account and never upload data to servers**.
- Signing in with a BlueLink Pro account is required **only** if you choose to enable optional cloud features: **Global Track**, **People Tracking**, **My Devices (Lost Mode)**, and **cloud synchronization**.

---

## 2. Information Processed When You Use Optional Online Pro Features

### A. Account & Authentication Data (Firebase Authentication & Google Sign-In)
When you create an account or sign in via Email/Password or Google Sign-In (Android Credential Manager):
- **Data collected**: Firebase User ID (`uid`), email address, display name, sign-in provider identifier (`password` or `google.com`), and server-verified Pro entitlement status.
- **Purpose**: Authenticate your account, persist your session across restarts, support password resets, and verify your paid BlueLink Pro entitlement on the server.

### B. Global Track, People Tracking & My Devices (Cloud Firestore & Cloud Functions)
Only when you are signed in, entitled, and explicitly enable Global Track / My Devices:
- **Encrypted Location Payloads**: Latitude, longitude, GPS accuracy, speed, and timestamp are encrypted on-device with **AES-256-GCM** before upload.
- **Device Metadata**: Device name, hardware model, battery percentage, charging state, live vs. last-known status, and Lost Mode state.
- **Mutual People Tracking**: Location sharing with other BlueLink Pro users requires mutual invitation acceptance. Free BlueLink installations cannot access Global Track. You can pause sharing or revoke any peer immediately.
- **My Devices**: Registered devices and Lost Mode last-known coordinates are strictly isolated to your authenticated owner account.
- **Geofences**: User-defined geofence names, coordinates, and radii used to trigger enter/exit alerts.
- **Optional Location History (OFF by default)**: Cloud location history is **disabled by default**. It is recorded only if you explicitly enable it and can be deleted (individual entries or all history) at any time.

### C. Push Notifications (Firebase Cloud Messaging)
- **Data collected**: Device FCM registration token (when signed in to Global Track).
- **Purpose**: Deliver Lost Mode alerts, geofence notifications, and Global Track invitations.

### D. App Integrity & Purchase Entitlement Verification (Firebase App Check / Play Integrity)
- **Data collected**: Play Integrity attestation tokens and server-side Google Play Pro entitlement checks.
- **Purpose**: Protect backend APIs from abuse and verify legitimate paid BlueLink Pro access on the server (never relying solely on a local flag).

### E. Online Street & Hybrid Maps (MapLibre Native)
When your device has internet access and you view the **Find** screen in **Street** or **Hybrid** mode:
- **Tile Requests**: MapLibre requests map tiles over HTTPS from the configured map provider (default testing provider: OpenStreetMap `tile.openstreetmap.org` under the OpenStreetMap Tile Usage Policy, or a user-configured hosted/self-hosted raster, vector, or satellite tile provider).
- **Data transmitted to tile provider**: Standard HTTP request metadata (IP address, requested map tile coordinates/zoom level, and an identifying application `User-Agent`: `BlueLinkPro/<version> (Android; com.bluelink.voice.pro)`).
- **Caching & Offline Behavior**: Standard HTTP cache headers are honored. Bulk downloading and offline tile prefetching from community tile servers are strictly disabled. When your device goes offline, online tile requests stop automatically and the app falls back to your imported offline `.mbtiles` map or local Radar mode.

---

## 3. Permissions & How They Are Used

- **Microphone (`RECORD_AUDIO`) & Audio Settings (`MODIFY_AUDIO_SETTINGS`)**: Live voice/video calls, Push-to-Talk, group voice sessions, and chat video clips. Live call audio is Opus-encoded, AES-256-GCM encrypted over Bluetooth, and never uploaded to servers.
- **Camera (`CAMERA`)**: Live peer-to-peer Bluetooth video calls and local chat photo/video capture.
- **Location (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`)**: Local GPS compass/radar, offline maps, and—only when explicitly enabled—encrypted Bluetooth Find Friends or Pro Global Track.
- **Bluetooth & Nearby Devices (`BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`)**: Peer discovery, RFCOMM voice/chat/group links, and local BLE RSSI proximity. `BLUETOOTH_SCAN` declares `neverForLocation` on Android 12+.
- **Internet & Network State (`INTERNET`, `ACCESS_NETWORK_STATE`)**: Used exclusively for Firebase Authentication, Global Track cloud sync, FCM alerts, App Check integrity verification, and online map tiles in BlueLink Pro.
- **Foreground Services & Notifications (`FOREGROUND_SERVICE_*`, `POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT`)**: Reliable active calls, Bluetooth connections, live location sharing with persistent notifications, and incoming call alerts.

---

## 4. Security & Encryption

- **Bluetooth P2P Communication**: Ephemeral ECDH (NIST P-256) key agreement, **AES-256-GCM** authenticated encryption with AAD, 64-packet anti-replay window, 6-digit SAS mutual identity verification, and memory key zeroization.
- **Cloud Global Track Data**: Client-side **AES-256-GCM** encryption for stored coordinates, HTTPS/TLS encryption in transit, server-side authorization checks in Cloud Functions, strict Firestore Security Rules, and Firebase App Check (Play Integrity).
- **Encrypted Trusted-Device Backups**: Trusted identity exports encrypt public identity metadata with user passphrases and **never** export private keys or session keys in plaintext.
- **No Cloud Auto Backup**: `android:allowBackup="false"` prevents unintended OS cloud backup of local private keys or chat history.

---

## 5. Third-Party Services & No Advertising

- **Zero Ads & Zero Data Sales**: BlueLink Pro contains **no advertising SDKs**, **no ad tracking**, and we **never sell or rent** user data or location data to third parties.
- **Service Providers**:
  - **Google Firebase** (Authentication, Cloud Firestore, Cloud Functions, Cloud Messaging, App Check / Play Integrity) — [Firebase Privacy & Security](https://firebase.google.com/support/privacy).
  - **Map Tile Providers** — OpenStreetMap Foundation (default testing tiles, [OSMF Privacy Policy](https://osmfoundation.org/wiki/Privacy_Policy)) or any commercial/self-hosted map tile provider you configure in Settings/Find.

---

## 6. Data Retention, User Controls & Account Deletion

You remain in full control of your data:
- **Continue Offline**: You may use Bluetooth calling, chat, and offline maps without signing in.
- **Pause or Revoke Tracking**: Pause Global Track sharing or revoke any approved contact at any time.
- **Delete Location History**: Clear individual entries or all encrypted location history at any time.
- **Permanent Account & Cloud Data Deletion (In-App)**:
  1. Open **BlueLink Pro** → tap the **Account** icon in the top bar → **Account Profile**.
  2. Tap **Delete Account & All Cloud Data** and confirm.
  3. This immediately invokes our server-side erasure function (`deleteGlobalTrackAccountData`) to permanently delete your Firestore profile, registered devices, shared locations, invites, grants, geofences, and encrypted location history, and then permanently deletes your Firebase Authentication account.
- **Deletion Request by Email**: If you no longer have access to the app, email [madhukarbabulal5@gmail.com](mailto:madhukarbabulal5@gmail.com) from your registered account email with subject `"Delete BlueLink Pro Account"`, and we will delete all associated cloud records within 7 days.

---

## 7. Children's Privacy

BlueLink Pro is not directed to children under 13 (or the applicable digital consent age in your jurisdiction), and we do not knowingly collect personal data from children. If you believe a child has created an account, contact us immediately for deletion.

---

## 8. Changes to This Privacy Policy

Updates to this Privacy Policy will be posted here with an updated "Last updated" date.

---

## 9. Contact Information

- **Developer**: Babu Lal Mandal
- **Email**: [madhukarbabulal5@gmail.com](mailto:madhukarbabulal5@gmail.com)
- **GitHub Repository**: [https://github.com/babulal85k/BlueLink](https://github.com/babulal85k/BlueLink)
- **BlueLink Pro Privacy Policy URL**: [https://github.com/babulal85k/BlueLink/blob/main/PRIVACY_POLICY_PRO.md](https://github.com/babulal85k/BlueLink/blob/main/PRIVACY_POLICY_PRO.md)
- **Hosted Web Policy URL**: [https://babulal85k.github.io/BlueLink/pro-privacy-policy.html](https://babulal85k.github.io/BlueLink/pro-privacy-policy.html)

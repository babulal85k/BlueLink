# BlueLink Free (100% Offline) vs. BlueLink Pro (Global Track) — Architecture & Distribution Guide

## 1. Strict Product Separation

| Dimension | BlueLink Free | BlueLink Pro |
| --- | --- | --- |
| **Phone Application ID** | `com.bluelink.voice` | `com.bluelink.voice.pro` |
| **Wear OS Application ID** | `com.bluelink.voice` | `com.bluelink.voice.pro` |
| **Phone Version** | `3.0` (`versionCode = 6`) | `1.0.0-pro` (`versionCode = 1`) |
| **Wear Version** | `3.0-wear` (`versionCode = 1007`) | `1.0.0-pro-wear` (`versionCode = 1001`) |
| **Signing Config** | `keystore.properties` (`freeRelease`) | `keystore.pro.properties` (`proRelease`, independent RSA-4096 key) |
| **INTERNET Permission** | **Removed** (`tools:node="remove"`) | **Enabled** (for Global Track cloud sync) |
| **Firebase / Cloud SDKs** | **0 dependencies** (`freeReleaseRuntimeClasspath`) | `proImplementation`: Firebase Auth, Firestore, Cloud Functions, FCM, App Check Play Integrity |
| **Offline Capabilities** | Full RFCOMM calling/PTT, E2EE, chat, Bluetooth Find Friends, local GPS, offline MapLibre MBTiles, local verified contacts, Wear OS | All Free offline capabilities + Multi-Peer Groups, Advanced Find, Vault/Audit/Migration, Pro Themes, Wear OS Pro |
| **Online Global Track** | **Strictly excluded** (not compiled into Free) | **Exclusive to entitled Pro accounts**: People Tracking (Pro-to-Pro), My Devices, Lost-Device last-known, Geofencing, Alerts, Opt-in History (OFF by default), Cloud Sync, Account & Location Deletion |

## 2. Server-Side Pro Entitlement (Paid Google Play App Model)

- BlueLink Pro is distributed as a **separately paid Google Play application** (`com.bluelink.voice.pro`) with no in-app subscriptions or one-time IAP unlock.
- Backend endpoints (`backend/firebase/functions/index.js` + `backend/firebase/firestore.rules`) **never trust a client-side `isPro` flag**.
- Server-side authorization enforces:
  1. **Firebase App Check (Play Integrity)** bound to the Pro Firebase Android app (`com.bluelink.voice.pro`).
  2. **`verifyProEntitlement` Cloud Function** decoding the Google Play Integrity token server-side (`appIntegrity.packageName === 'com.bluelink.voice.pro'`, `appRecognitionVerdict === 'PLAY_RECOGNIZED'`, `appLicensingVerdict === 'LICENSED'`) before minting the Firebase Auth custom claim `{ bluelinkPro: true, proPackageId: 'com.bluelink.voice.pro' }`.
  3. **Every Firestore rule and Cloud Function** verifies `request.auth.token.bluelinkPro == true && request.auth.token.proPackageId == 'com.bluelink.voice.pro'`. Free installations (`com.bluelink.voice`) are rejected on every Global Track API call.

## 3. Firebase Deployment (BlueLink Pro Only — Never Required for Free)

BlueLink Free builds and operates 100% without a Firebase project. To activate BlueLink Pro's Global Track cloud backend:

1. Create a Firebase project and register Android app `com.bluelink.voice.pro`.
2. Download `google-services.json` to `app/src/pro/google-services.json` (never place in `app/src/free/` or `app/src/main/`).
3. Enable Firebase Auth, Cloud Firestore, Cloud Functions, FCM, and App Check (Play Integrity provider).
4. Review and deploy `backend/firebase/firestore.rules`, `backend/firebase/firestore.indexes.json`, and `backend/firebase/functions/index.js`.

## 4. Safe Local Migration (Free -> Pro)

- Free-app data is **never uploaded automatically** to the cloud.
- Users migrating from Free to Pro use `TrustedIdentityBackupManager` (`PBKDF2WithHmacSHA256` 120,000 iterations + `AES-256-GCM`) to export public verified identities only (private keys and AES session keys are never exported).
- Imported identities enter a `PendingMigratedIdentity` queue and are **never automatically trusted** until validated against the peer's live ECDH P-256 public identity key or fresh manual 6-digit SAS verification.

# Privacy Policy for BlueLink Voice

**Last updated**: November 30, 2026

**BlueLink Voice** ("the Application", "we", "us", or "our") is developed and maintained by **Babu Lal Mandal** ("Developer"). This Privacy Policy describes how we handle information in connection with the Application.

---

## 1. Summary: 100% Offline & Zero Data Collection

BlueLink Voice is designed with privacy and security as core architectural principles:
- **No Data Collection**: We do **not** collect, store, log, harvest, or track any personal information, device identifiers, or usage data.
- **No Cloud Servers**: The Application operates **100% offline**. It has no backend servers, no cloud databases, and no remote infrastructure.
- **No Third-Party SDKs**: The Application contains zero advertising SDKs, zero analytics trackers, and zero third-party telemetry frameworks.
- **Peer-to-Peer Bluetooth Only**: All communications occur exclusively between two physically nearby Android devices over direct Bluetooth Classic RFCOMM.

---

## 2. Permissions & How They Are Used

The Application requests only the minimal set of Android runtime permissions necessary to provide peer-to-peer voice calling:

### A. Microphone (`android.permission.RECORD_AUDIO`)
- **Purpose**: Required to capture your voice during active two-way phone calls or when holding the Push-To-Talk (PTT) speaking button.
- **Processing**: Audio is captured in 20ms frames, encoded in real-time using the open-source Concentus Opus codec, and encrypted before transmission.
- **Storage**: Voice audio is **never recorded to disk, never cached, and never transmitted over the internet**. Audio streams directly and ephemerally to your connected Bluetooth peer.

### B. Bluetooth & Nearby Devices (`BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`)
- **Purpose**: Required to discover nearby devices running BlueLink, establish user-approved Bluetooth pairing, and maintain direct RFCOMM communication.
- **Location Exemption (`neverForLocation`)**: We strongly assert through the `android:usesPermissionFlags="neverForLocation"` manifest declaration that Bluetooth scanning is used solely to discover and connect to communication peers and is **never** used to determine, track, or infer your physical location.

### C. Foreground Service & Audio Settings (`FOREGROUND_SERVICE`, `RECORD_AUDIO`, `CONNECTED_DEVICE`)
- **Purpose**: Required to keep your voice call active if you switch apps or lock your phone, and to route audio between the speakerphone and handset earpiece.
- **Notifications (`POST_NOTIFICATIONS`)**: Displays an ongoing notification during active calls with quick controls to Mute or End Call.

---

## 3. End-to-End Encryption & Security

All communications between devices are protected by authenticated end-to-end encryption:
- **Key Exchange**: Ephemeral Elliptic Curve Diffie-Hellman (ECDH over NIST P-256) establishes unique session keys for every connection.
- **Authenticated Cipher**: Audio and control packets are encrypted using **AES-256-GCM** with Additional Authenticated Data (AAD) bound to packet headers, preventing tampering or eavesdropping.
- **Anti-Replay Protection**: Packets are verified against a 64-packet sliding window to prevent replay attacks.
- **Mutual Verification**: Users can verbally verify cryptographic safety numbers (Short Authentication String) or 32-hex fingerprints to authenticate their peer.
- **Key Zeroization**: All ephemeral session keys are permanently overwritten with zeros in memory when a call or session terminates.

---

## 4. Children’s Privacy

The Application does not collect, solicit, or process personal information from anyone, including children under the age of 13 (or under the applicable age of consent in your jurisdiction). It is suitable for users of all ages.

---

## 5. Third-Party Links & Services

The Application does not link to third-party websites or services and does not integrate third-party APIs.

---

## 6. Changes to This Privacy Policy

If we update our Privacy Policy, changes will be posted in this document and reflected in the "Last updated" date at the top of this page.

---

## 7. Contact Information

If you have any questions or feedback regarding this Privacy Policy or BlueLink Voice, please contact:

- **Developer**: Babu Lal Mandal
- **Email**: [madhukarbabulal5@gmail.com](mailto:madhukarbabulal5@gmail.com)
- **GitHub Repository**: [https://github.com/babulal85k/BlueLink](https://github.com/babulal85k/BlueLink)
- **Privacy Policy URL**: [https://github.com/babulal85k/BlueLink/blob/main/PRIVACY_POLICY.md](https://github.com/babulal85k/BlueLink/blob/main/PRIVACY_POLICY.md)

#!/usr/bin/env node
/**
 * BlueLink Pro — Super Admin Bootstrap Script (Run Locally by Project Owner ONLY)
 *
 * Usage (from backend/firebase/):
 *   node scripts/set-admin-claim.js user@example.com
 *   node scripts/set-admin-claim.js <firebase-uid>
 *
 * Requires GOOGLE_APPLICATION_CREDENTIALS or `gcloud auth application-default login`
 * for project `bluelink-pro`.
 */
const admin = require("../functions/node_modules/firebase-admin");

const target = process.argv[2];
if (!target) {
  console.error("Usage: node scripts/set-admin-claim.js <email-or-uid>");
  process.exit(1);
}

admin.initializeApp({ projectId: "bluelink-pro" });

async function main() {
  const user = target.includes("@")
    ? await admin.auth().getUserByEmail(target)
    : await admin.auth().getUser(target);

  const existing = user.customClaims || {};
  await admin.auth().setCustomUserClaims(user.uid, {
    ...existing,
    bluelinkAdmin: true,
    bluelinkPro: true,
    proPackageId: "com.bluelink.voice.pro",
    proVerifiedAt: Date.now(),
  });

  console.log(`Granted BlueLink Pro Admin + Pro entitlement to ${user.email || user.uid} (uid=${user.uid}).`);
  console.log("Sign out and back in (or tap Refresh in BlueLink Pro) for the new ID token claims to take effect.");
}

main().catch((err) => {
  console.error("Failed to assign admin claim:", err.message);
  process.exit(1);
});

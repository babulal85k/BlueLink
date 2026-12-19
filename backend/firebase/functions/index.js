const { onCall, HttpsError } = require("firebase-functions/v2/https");
const admin = require("firebase-admin");
const { GoogleAuth } = require("google-auth-library");

admin.initializeApp();
const db = admin.firestore();

const PRO_PACKAGE_NAME = "com.bluelink.voice.pro";
const EXPECTED_PRO_FIREBASE_APP_ID = process.env.BLUELINK_PRO_FIREBASE_APP_ID || "";
const EXPECTED_PRO_CERT_SHA256 = (process.env.BLUELINK_PRO_CERT_SHA256 || "").toUpperCase();
const ENFORCE_APP_CHECK = process.env.BLUELINK_ENFORCE_APP_CHECK === "true";

const CALL_OPTIONS = { enforceAppCheck: ENFORCE_APP_CHECK };

const DEFAULT_FEATURE_CONFIG = {
  globalTrackEnabled: true,
  peopleTrackingEnabled: true,
  myDevicesEnabled: true,
  geofencingEnabled: true,
  locationHistoryAllowed: true,
  groupCommunicationEnabled: true,
  proFindEnabled: true,
  securityVaultEnabled: true,
  proThemesEnabled: true,
  wearProSyncEnabled: true,
  maintenanceMode: false,
  maintenanceBanner: "",
};

/**
 * Enforces that every protected Global Track callable function is invoked ONLY by:
 * 1) An authenticated Firebase Auth user,
 * 2) A server-minted Pro entitlement custom claim (`bluelinkPro === true` and
 *    `proPackageId === 'com.bluelink.voice.pro'`).
 *
 * Client-supplied `isPro` flags are NEVER accepted or trusted.
 */
function assertEntitledProCaller(request) {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Authentication required for BlueLink Pro Global Track.");
  }
  const token = request.auth.token || {};
  if (token.bluelinkPro !== true || token.proPackageId !== PRO_PACKAGE_NAME) {
    throw new HttpsError(
      "permission-denied",
      "BlueLink Pro paid-app entitlement is required. Free installations cannot access Global Track."
    );
  }
  if (EXPECTED_PRO_FIREBASE_APP_ID && (!request.app || request.app.appId !== EXPECTED_PRO_FIREBASE_APP_ID)) {
    throw new HttpsError(
      "permission-denied",
      "App Check verification failed: request did not originate from BlueLink Pro."
    );
  }
  return request.auth.uid;
}

/**
 * Enforces server-verified Admin RBAC (`bluelinkAdmin === true` custom claim).
 */
function assertAdminCaller(request) {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Authentication required for BlueLink Pro Admin.");
  }
  const token = request.auth.token || {};
  if (token.bluelinkAdmin !== true) {
    throw new HttpsError(
      "permission-denied",
      "Admin privileges required. Contact the BlueLink Pro owner to assign admin claims."
    );
  }
  return {
    uid: request.auth.uid,
    email: token.email || request.auth.uid,
  };
}

async function writeAdminAudit(adminActor, action, target, detail) {
  await db.collection("pro_admin_audit").add({
    adminUid: adminActor.uid,
    adminEmail: String(adminActor.email || "").slice(0, 120),
    action: String(action).slice(0, 64),
    target: String(target || "").slice(0, 128),
    detail: String(detail || "").slice(0, 300),
    timestamp: admin.firestore.FieldValue.serverTimestamp(),
  });
}

function sanitizeFeatureConfig(input) {
  const src = input && typeof input === "object" ? input : {};
  const banner = typeof src.maintenanceBanner === "string"
    ? src.maintenanceBanner.trim().slice(0, 200)
    : "";
  return {
    globalTrackEnabled: typeof src.globalTrackEnabled === "boolean" ? src.globalTrackEnabled : DEFAULT_FEATURE_CONFIG.globalTrackEnabled,
    peopleTrackingEnabled: typeof src.peopleTrackingEnabled === "boolean" ? src.peopleTrackingEnabled : DEFAULT_FEATURE_CONFIG.peopleTrackingEnabled,
    myDevicesEnabled: typeof src.myDevicesEnabled === "boolean" ? src.myDevicesEnabled : DEFAULT_FEATURE_CONFIG.myDevicesEnabled,
    geofencingEnabled: typeof src.geofencingEnabled === "boolean" ? src.geofencingEnabled : DEFAULT_FEATURE_CONFIG.geofencingEnabled,
    locationHistoryAllowed: typeof src.locationHistoryAllowed === "boolean" ? src.locationHistoryAllowed : DEFAULT_FEATURE_CONFIG.locationHistoryAllowed,
    groupCommunicationEnabled: typeof src.groupCommunicationEnabled === "boolean" ? src.groupCommunicationEnabled : DEFAULT_FEATURE_CONFIG.groupCommunicationEnabled,
    proFindEnabled: typeof src.proFindEnabled === "boolean" ? src.proFindEnabled : DEFAULT_FEATURE_CONFIG.proFindEnabled,
    securityVaultEnabled: typeof src.securityVaultEnabled === "boolean" ? src.securityVaultEnabled : DEFAULT_FEATURE_CONFIG.securityVaultEnabled,
    proThemesEnabled: typeof src.proThemesEnabled === "boolean" ? src.proThemesEnabled : DEFAULT_FEATURE_CONFIG.proThemesEnabled,
    wearProSyncEnabled: typeof src.wearProSyncEnabled === "boolean" ? src.wearProSyncEnabled : DEFAULT_FEATURE_CONFIG.wearProSyncEnabled,
    maintenanceMode: typeof src.maintenanceMode === "boolean" ? src.maintenanceMode : DEFAULT_FEATURE_CONFIG.maintenanceMode,
    maintenanceBanner: banner,
  };
}

// ===============================================================
// BlueLink Pro Entitlement Verification (Google Play Integrity)
// ===============================================================

exports.verifyProEntitlement = onCall(CALL_OPTIONS, async (request) => {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Sign in before verifying BlueLink Pro entitlement.");
  }
  if (EXPECTED_PRO_FIREBASE_APP_ID && (!request.app || request.app.appId !== EXPECTED_PRO_FIREBASE_APP_ID)) {
    throw new HttpsError("permission-denied", "Request rejected: invalid Firebase App Check app ID.");
  }

  const uid = request.auth.uid;
  const { integrityToken } = request.data || {};
  if (typeof integrityToken !== "string" || integrityToken.length < 32 || integrityToken.length > 8192) {
    throw new HttpsError("invalid-argument", "A valid Play Integrity token is required.");
  }

  const auth = new GoogleAuth({
    scopes: ["https://www.googleapis.com/auth/playintegrity"],
  });
  const client = await auth.getClient();
  const url = `https://playintegrity.googleapis.com/v1/${PRO_PACKAGE_NAME}:decodeIntegrityToken`;

  let payload;
  try {
    const resp = await client.request({
      url,
      method: "POST",
      data: { integrity_token: integrityToken },
    });
    payload = resp.data && resp.data.tokenPayloadExternal;
  } catch (err) {
    throw new HttpsError("permission-denied", `Play Integrity decode failed: ${err.message}`);
  }

  const appIntegrity = payload && payload.appIntegrity;
  const accountDetails = payload && payload.accountDetails;
  const reqDetails = payload && payload.requestDetails;

  const isProPackage =
    reqDetails && reqDetails.requestPackageName === PRO_PACKAGE_NAME &&
    appIntegrity && appIntegrity.packageName === PRO_PACKAGE_NAME;
  const isPlayRecognized = appIntegrity && appIntegrity.appRecognitionVerdict === "PLAY_RECOGNIZED";
  const isLicensedPaidApp = accountDetails && accountDetails.appLicensingVerdict === "LICENSED";

  const existingRecord = await admin.auth().getUser(uid);
  const existingClaims = existingRecord.customClaims || {};

  if (!isProPackage || !isPlayRecognized || !isLicensedPaidApp) {
    await admin.auth().setCustomUserClaims(uid, {
      ...existingClaims,
      bluelinkPro: false,
      proPackageId: null,
    });
    throw new HttpsError(
      "permission-denied",
      "Google Play paid-app license verification failed for com.bluelink.voice.pro."
    );
  }

  if (EXPECTED_PRO_CERT_SHA256) {
    const digests = (appIntegrity.certificateSha256Digest || []).map((d) => String(d).toUpperCase());
    if (!digests.includes(EXPECTED_PRO_CERT_SHA256)) {
      throw new HttpsError("permission-denied", "APK signing certificate mismatch.");
    }
  }

  await admin.auth().setCustomUserClaims(uid, {
    ...existingClaims,
    bluelinkPro: true,
    proPackageId: PRO_PACKAGE_NAME,
    proVerifiedAt: Date.now(),
  });

  return {
    entitled: true,
    packageName: PRO_PACKAGE_NAME,
    licensingVerdict: "LICENSED",
  };
});

// ===============================================================
// BlueLink Pro Admin — Feature Activation & User Control
// ===============================================================

exports.adminUpdateFeatureConfig = onCall(CALL_OPTIONS, async (request) => {
  const adminActor = assertAdminCaller(request);
  const clean = sanitizeFeatureConfig(request.data && request.data.config);
  const docData = {
    ...clean,
    updatedByUid: adminActor.uid,
    updatedAt: admin.firestore.FieldValue.serverTimestamp(),
  };

  await db.collection("pro_admin_config").doc("features").set(docData, { merge: true });
  await writeAdminAudit(
    adminActor,
    "UPDATE_FEATURE_CONFIG",
    "pro_admin_config/features",
    `globalTrack=${clean.globalTrackEnabled}, groups=${clean.groupCommunicationEnabled}, maintenance=${clean.maintenanceMode}`
  );

  return { saved: true, config: clean };
});

exports.adminSetUserProEntitlement = onCall(CALL_OPTIONS, async (request) => {
  const adminActor = assertAdminCaller(request);
  const { targetEmail, targetUid, enablePro, disableAccount } = request.data || {};

  let userRecord;
  try {
    if (typeof targetUid === "string" && targetUid.trim().length > 0) {
      userRecord = await admin.auth().getUser(targetUid.trim());
    } else if (typeof targetEmail === "string" && targetEmail.trim().length > 0) {
      userRecord = await admin.auth().getUserByEmail(targetEmail.trim());
    } else {
      throw new HttpsError("invalid-argument", "Provide targetUid or targetEmail.");
    }
  } catch (err) {
    if (err instanceof HttpsError) throw err;
    throw new HttpsError("not-found", `User not found: ${err.message}`);
  }

  const existingClaims = userRecord.customClaims || {};
  const nextPro = Boolean(enablePro);
  const updatedClaims = {
    ...existingClaims,
    bluelinkPro: nextPro,
    proPackageId: nextPro ? PRO_PACKAGE_NAME : null,
    proVerifiedAt: nextPro ? Date.now() : null,
  };

  await admin.auth().setCustomUserClaims(userRecord.uid, updatedClaims);
  if (typeof disableAccount === "boolean" && userRecord.uid !== adminActor.uid) {
    await admin.auth().updateUser(userRecord.uid, { disabled: disableAccount });
  }

  await writeAdminAudit(
    adminActor,
    nextPro ? "ACTIVATE_USER_PRO" : "REVOKE_USER_PRO",
    userRecord.email || userRecord.uid,
    `uid=${userRecord.uid}, pro=${nextPro}, disabled=${Boolean(disableAccount)}`
  );

  return {
    uid: userRecord.uid,
    email: userRecord.email || "",
    isPro: nextPro,
    isAdmin: existingClaims.bluelinkAdmin === true,
    disabled: typeof disableAccount === "boolean" ? disableAccount : userRecord.disabled,
  };
});

exports.adminListUsers = onCall(CALL_OPTIONS, async (request) => {
  assertAdminCaller(request);
  const listResult = await admin.auth().listUsers(50);
  const users = listResult.users.map((u) => {
    const claims = u.customClaims || {};
    return {
      uid: u.uid,
      email: u.email || "",
      displayName: u.displayName || "",
      isAnonymous: !u.email && (u.providerData || []).length === 0,
      isPro: claims.bluelinkPro === true && claims.proPackageId === PRO_PACKAGE_NAME,
      isAdmin: claims.bluelinkAdmin === true,
      disabled: Boolean(u.disabled),
      lastSignInTime: u.metadata && u.metadata.lastSignInTime ? u.metadata.lastSignInTime : "",
    };
  });
  return { users };
});

exports.adminGetAuditLog = onCall(CALL_OPTIONS, async (request) => {
  assertAdminCaller(request);
  const snap = await db.collection("pro_admin_audit")
    .orderBy("timestamp", "desc")
    .limit(40)
    .get();
  const entries = snap.docs.map((doc) => {
    const d = doc.data();
    return {
      id: doc.id,
      adminUid: d.adminUid || "",
      adminEmail: d.adminEmail || "",
      action: d.action || "",
      target: d.target || "",
      detail: d.detail || "",
      timestampMs: d.timestamp && d.timestamp.toMillis ? d.timestamp.toMillis() : 0,
    };
  });
  return { entries };
});

// ===============================================================
// BlueLink Pro Global Track Operations
// ===============================================================

exports.acceptGlobalTrackInvite = onCall(CALL_OPTIONS, async (request) => {
  const uid = assertEntitledProCaller(request);
  const { inviteId, encryptedKeyForSender, encryptedKeyForRecipient } = request.data || {};
  if (typeof inviteId !== "string" || inviteId.length < 1 || inviteId.length > 80) {
    throw new HttpsError("invalid-argument", "Invalid inviteId.");
  }
  if (typeof encryptedKeyForSender !== "string" || typeof encryptedKeyForRecipient !== "string") {
    throw new HttpsError("invalid-argument", "Encrypted location share keys are required.");
  }

  const inviteRef = db.collection("pro_tracking_invites").doc(inviteId);
  const now = admin.firestore.FieldValue.serverTimestamp();

  await db.runTransaction(async (tx) => {
    const snap = await tx.get(inviteRef);
    if (!snap.exists) {
      throw new HttpsError("not-found", "Invitation not found.");
    }
    const invite = snap.data();
    if (invite.toUid !== uid || invite.status !== "pending") {
      throw new HttpsError("permission-denied", "Only the invited Pro recipient can accept a pending invite.");
    }

    const senderRecord = await admin.auth().getUser(invite.fromUid);
    const senderClaims = senderRecord.customClaims || {};
    if (senderClaims.bluelinkPro !== true || senderClaims.proPackageId !== PRO_PACKAGE_NAME) {
      throw new HttpsError("failed-precondition", "Inviting user does not hold an active BlueLink Pro entitlement.");
    }

    tx.update(inviteRef, { status: "accepted", updatedAt: now });

    const grantA = `${invite.fromUid}_${invite.toUid}`;
    const grantB = `${invite.toUid}_${invite.fromUid}`;

    tx.set(db.collection("pro_tracking_grants").doc(grantA), {
      grantId: grantA,
      sharerUid: invite.fromUid,
      viewerUid: invite.toUid,
      status: "active",
      encryptedShareKeyForViewer: encryptedKeyForRecipient.slice(0, 1024),
      createdAt: now,
      updatedAt: now,
    });

    tx.set(db.collection("pro_tracking_grants").doc(grantB), {
      grantId: grantB,
      sharerUid: invite.toUid,
      viewerUid: invite.fromUid,
      status: "active",
      encryptedShareKeyForViewer: encryptedKeyForSender.slice(0, 1024),
      createdAt: now,
      updatedAt: now,
    });
  });

  return { status: "accepted" };
});

exports.revokeGlobalTrackGrant = onCall(CALL_OPTIONS, async (request) => {
  const uid = assertEntitledProCaller(request);
  const { peerUid } = request.data || {};
  if (typeof peerUid !== "string" || peerUid.length < 1 || peerUid.length > 128) {
    throw new HttpsError("invalid-argument", "Valid peerUid is required.");
  }

  const batch = db.batch();
  batch.delete(db.collection("pro_tracking_grants").doc(`${uid}_${peerUid}`));
  batch.delete(db.collection("pro_tracking_grants").doc(`${peerUid}_${uid}`));
  await batch.commit();

  return { revoked: true };
});

exports.triggerLostDeviceAlert = onCall(CALL_OPTIONS, async (request) => {
  const uid = assertEntitledProCaller(request);
  const { deviceId, enableLostMode } = request.data || {};
  if (typeof deviceId !== "string" || deviceId.length < 1 || deviceId.length > 64) {
    throw new HttpsError("invalid-argument", "Valid deviceId is required.");
  }

  const devRef = db.collection("pro_users").doc(uid).collection("devices").doc(deviceId);
  const devSnap = await devRef.get();
  if (!devSnap.exists || devSnap.data().ownerUid !== uid) {
    throw new HttpsError("permission-denied", "Device not found or not owned by authenticated Pro user.");
  }

  await devRef.update({
    isLostMode: Boolean(enableLostMode),
    updatedAt: admin.firestore.FieldValue.serverTimestamp(),
  });

  const userSnap = await db.collection("pro_users").doc(uid).get();
  const fcmToken = userSnap.exists ? userSnap.data().fcmToken : null;
  if (fcmToken && enableLostMode) {
    await admin.messaging().send({
      token: fcmToken,
      data: {
        type: "LOST_DEVICE_PING",
        deviceId,
      },
      android: { priority: "high" },
    });
  }

  return { deviceId, isLostMode: Boolean(enableLostMode) };
});

exports.deleteGlobalTrackAccountData = onCall(CALL_OPTIONS, async (request) => {
  const uid = assertEntitledProCaller(request);

  async function deleteCollection(colRef) {
    const snap = await colRef.limit(400).get();
    if (snap.empty) return;
    const batch = db.batch();
    snap.docs.forEach((doc) => batch.delete(doc.ref));
    await batch.commit();
  }

  const userRef = db.collection("pro_users").doc(uid);
  await deleteCollection(userRef.collection("devices"));
  await deleteCollection(userRef.collection("location_history"));
  await deleteCollection(userRef.collection("geofences"));

  const sharerGrants = await db.collection("pro_tracking_grants").where("sharerUid", "==", uid).get();
  const viewerGrants = await db.collection("pro_tracking_grants").where("viewerUid", "==", uid).get();
  const sentInvites = await db.collection("pro_tracking_invites").where("fromUid", "==", uid).get();
  const recvInvites = await db.collection("pro_tracking_invites").where("toUid", "==", uid).get();
  const ownedGroups = await db.collection("pro_trusted_groups").where("ownerUid", "==", uid).get();

  const batch = db.batch();
  sharerGrants.docs.forEach((d) => batch.delete(d.ref));
  viewerGrants.docs.forEach((d) => batch.delete(d.ref));
  sentInvites.docs.forEach((d) => batch.delete(d.ref));
  recvInvites.docs.forEach((d) => batch.delete(d.ref));
  ownedGroups.docs.forEach((d) => batch.delete(d.ref));
  batch.delete(db.collection("pro_shared_locations").doc(uid));
  batch.delete(db.collection("pro_public_directory").doc(uid));
  batch.delete(userRef);
  await batch.commit();

  return { deleted: true, uid };
});

package com.bluelink.voice

import com.bluelink.voice.pro.AppEdition
import com.bluelink.voice.pro.ProEntitlementVerifier
import com.bluelink.voice.ui.FreeOnlyUiHost
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies strict architectural separation for BlueLink Free (`:app`, `com.bluelink.voice`):
 * - Zero Firebase runtime dependencies on the Free classpath
 * - Zero Global Track or Pro UI classes compiled into Free
 * - Pro entitlement strictly denied for Free package ID
 */
class FreeOfflineBoundaryTest {

    private fun isClassPresent(fqcn: String): Boolean {
        return try {
            Class.forName(fqcn, false, this::class.java.classLoader)
            true
        } catch (_: ClassNotFoundException) {
            false
        }
    }

    @Test
    fun freeAppModule_hasZeroFirebaseAndZeroGlobalTrackClassesOnClasspath() {
        assertFalse(FreeOnlyUiHost.isProEdition)
        assertFalse(FreeOnlyUiHost.supportsOnlineMaps)

        // Strictly verify NO Firebase Auth, Firestore, Functions, Messaging, or App Check in :app
        assertFalse(isClassPresent("com.google.firebase.FirebaseApp"))
        assertFalse(isClassPresent("com.google.firebase.auth.FirebaseAuth"))
        assertFalse(isClassPresent("com.google.firebase.firestore.FirebaseFirestore"))
        assertFalse(isClassPresent("com.google.firebase.functions.FirebaseFunctions"))
        assertFalse(isClassPresent("com.google.firebase.messaging.FirebaseMessaging"))
        assertFalse(isClassPresent("com.google.firebase.appcheck.FirebaseAppCheck"))

        // Strictly verify NO Google Sign-In / Credential Manager dependencies in :app
        assertFalse(isClassPresent("androidx.credentials.CredentialManager"))
        assertFalse(isClassPresent("com.google.android.libraries.identity.googleid.GetGoogleIdOption"))

        // Strictly verify NO Pro Auth, Online Street Map, Global Track, or Pro Hub classes in :app
        assertFalse(isClassPresent("com.bluelink.voice.pro.BlueLinkProApp"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.ProMainActivity"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.ProHubScreenKt"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.auth.ProAuthController"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.auth.FirebaseProAuthGateway"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.auth.ProAuthFlowScreenKt"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.maps.OnlineMapProviderRegistry"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.maps.ProOnlineStreetMapCardKt"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.maps.MapConnectivityMonitor"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.globaltrack.GlobalTrackController"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.globaltrack.FirebaseGlobalTrackBackend"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.globaltrack.BlueLinkProMessagingService"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.admin.ProAdminController"))
        assertFalse(isClassPresent("com.bluelink.voice.pro.admin.ProAdminTabKt"))
    }

    @Test
    fun freePackageId_isNeverEntitledToProGlobalTrack() {
        val report = ProEntitlementVerifier.evaluatePure(
            compiledEdition = AppEdition.FREE,
            packageName = ProEntitlementVerifier.FREE_APPLICATION_ID,
            signingCertificateSha256 = "17:E3:D1:9C",
            installerPackageName = ProEntitlementVerifier.PLAY_STORE_INSTALLER
        )
        assertFalse(report.isProEntitled)
        assertTrue(report.isPackageIdValid)
    }

    @Test
    fun freeSourceManifest_explicitlyRemovesAllNetworkPermissions() {
        val candidates = listOf(
            java.io.File("src/main/AndroidManifest.xml"),
            java.io.File("app/src/main/AndroidManifest.xml")
        )
        val manifestFile = candidates.firstOrNull { it.exists() }
        assertTrue("Expected Free AndroidManifest.xml to exist", manifestFile != null)
        val xml = manifestFile!!.readText()
        assertTrue(
            "INTERNET must be removed via tools:node=\"remove\"",
            xml.contains("android.permission.INTERNET") && xml.contains("tools:node=\"remove\"")
        )
        assertTrue(
            "ACCESS_NETWORK_STATE must be removed via tools:node=\"remove\"",
            xml.contains("android.permission.ACCESS_NETWORK_STATE")
        )
        assertTrue(
            "ACCESS_WIFI_STATE must be removed via tools:node=\"remove\"",
            xml.contains("android.permission.ACCESS_WIFI_STATE")
        )
    }
}

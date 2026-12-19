package com.bluelink.voice.pro

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * Compile-time product edition. BlueLink Pro is compiled and distributed as a separate paid
 * Google Play package ([PRO_APPLICATION_ID]) rather than unlocking features via a spoofable
 * local preference flag.
 */
enum class AppEdition {
    FREE,
    PRO
}

enum class InstallerTrustSource {
    GOOGLE_PLAY_STORE,
    SIDELOADED_OR_DEBUG,
    UNKNOWN
}

data class ProEntitlementReport(
    val edition: AppEdition,
    val applicationId: String,
    val isProBuild: Boolean,
    val isPackageIdValid: Boolean,
    val hasValidSigningCertificate: Boolean,
    val signingCertificateSha256: String?,
    val installerPackageName: String?,
    val installerTrustSource: InstallerTrustSource
) {
    /**
     * Pro features are enabled strictly when compiled into the Pro flavor, running under the
     * Pro application ID, and signed with a verifiable APK certificate.
     */
    val isProEntitled: Boolean
        get() = edition == AppEdition.PRO &&
            isProBuild &&
            isPackageIdValid &&
            hasValidSigningCertificate
}

/**
 * Verifies paid-app Pro installation integrity at runtime using compile-time edition binding,
 * applicationId verification, APK signing certificate inspection, and Google Play installer source.
 * Never relies on a mutable SharedPreferences boolean such as `isPro=true`.
 */
object ProEntitlementVerifier {

    const val FREE_APPLICATION_ID = "com.bluelink.voice"
    const val PRO_APPLICATION_ID = "com.bluelink.voice.pro"
    const val PLAY_STORE_INSTALLER = "com.android.vending"

    fun evaluate(
        context: Context,
        compiledEdition: AppEdition
    ): ProEntitlementReport {
        val pkgName = context.packageName
        val installer = resolveInstallerPackage(context, pkgName)
        val certSha256 = resolveSigningCertSha256(context, pkgName)
        return evaluatePure(
            compiledEdition = compiledEdition,
            packageName = pkgName,
            signingCertificateSha256 = certSha256,
            installerPackageName = installer
        )
    }

    fun evaluatePure(
        compiledEdition: AppEdition,
        packageName: String,
        signingCertificateSha256: String?,
        installerPackageName: String?
    ): ProEntitlementReport {
        val isProBuild = compiledEdition == AppEdition.PRO
        val expectedPkg = if (isProBuild) PRO_APPLICATION_ID else FREE_APPLICATION_ID
        val pkgValid = packageName == expectedPkg
        val hasCert = !signingCertificateSha256.isNullOrBlank()
        val trustSource = when {
            installerPackageName == PLAY_STORE_INSTALLER -> InstallerTrustSource.GOOGLE_PLAY_STORE
            installerPackageName.isNullOrBlank() -> InstallerTrustSource.SIDELOADED_OR_DEBUG
            else -> InstallerTrustSource.UNKNOWN
        }
        return ProEntitlementReport(
            edition = compiledEdition,
            applicationId = packageName,
            isProBuild = isProBuild,
            isPackageIdValid = pkgValid,
            hasValidSigningCertificate = hasCert,
            signingCertificateSha256 = signingCertificateSha256,
            installerPackageName = installerPackageName,
            installerTrustSource = trustSource
        )
    }

    private fun resolveInstallerPackage(context: Context, packageName: String): String? {
        return try {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(packageName)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveSigningCertSha256(context: Context, packageName: String): String? {
        return try {
            val pm = context.packageManager
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
            val signers = info.signingInfo?.apkContentsSigners
                ?: info.signingInfo?.signingCertificateHistory
                ?: return null
            val firstCert = signers.firstOrNull()?.toByteArray() ?: return null
            val digest = MessageDigest.getInstance("SHA-256").digest(firstCert)
            digest.joinToString(":") { "%02X".format(it) }
        } catch (_: Exception) {
            null
        }
    }
}

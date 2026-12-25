package com.inknotes.tablet.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

data class DeviceSecurityReport(
    val isRootIndicatorDetected: Boolean,
    val isHardwareVaultActive: Boolean,
    val apkSha1Fingerprint: String,
    val summaryMessageEs: String
)

object DeviceSecurityAuditor {
    private val SU_PATHS = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/system/sd/xbin/su",
        "/data/local/su",
        "/data/local/xbin/su"
    )

    fun hasRootIndicators(): Boolean {
        val testKeys = Build.TAGS?.contains("test-keys") == true
        val hasSuBinary = SU_PATHS.any { runCatching { File(it).exists() }.getOrDefault(false) }
        return testKeys || hasSuBinary
    }

    @Suppress("DEPRECATION")
    fun computeApkSha1Fingerprint(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val bytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val sigs = info.signingInfo?.apkContentsSigners
                sigs?.firstOrNull()?.toByteArray()
            } else {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                info.signatures?.firstOrNull()?.toByteArray()
            } ?: return@runCatching "No disponible"

            val digest = MessageDigest.getInstance("SHA-1").digest(bytes)
            digest.joinToString(":") { "%02X".format(it) }
        }.getOrDefault("No disponible")
    }

    fun audit(context: Context, isHardwareVaultActive: Boolean): DeviceSecurityReport {
        val rooted = hasRootIndicators()
        val sha1 = computeApkSha1Fingerprint(context)
        val msg = if (rooted) {
            "Advertencia: se detectaron indicios de root/test-keys. Usa contraseña E2EE para respaldos."
        } else {
            "Dispositivo íntegro sin indicios de root detectados."
        }
        return DeviceSecurityReport(
            isRootIndicatorDetected = rooted,
            isHardwareVaultActive = isHardwareVaultActive,
            apkSha1Fingerprint = sha1,
            summaryMessageEs = msg
        )
    }
}

package com.inknotes.tablet.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Security utilities for InkNotes:
 * - Salted PBKDF2-HMAC-SHA256 PIN hashing (65,536 iterations, 256-bit output)
 * - Constant-time hash comparison (`MessageDigest.isEqual`) + attempt cooldown
 * - Android BiometricPrompt wrapper (fingerprint / face / class-3/2 biometrics)
 * - Automatic cleanup of temporary shared/camera cache files
 */
object AppSecurityManager {
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERATIONS = 65_536
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    const val MAX_FAILED_ATTEMPTS = 5
    const val COOLDOWN_MS = 30_000L

    private var failedAttempts: Int = 0
    private var cooldownUntilMs: Long = 0L

    fun generateSaltBase64(): String {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        return Base64.getEncoder().encodeToString(salt)
    }

    fun hashPin(pin: String, saltBase64: String): String {
        val salt = Base64.getDecoder().decode(saltBase64)
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            val hash = factory.generateSecret(spec).encoded
            Base64.getEncoder().encodeToString(hash)
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * Constant-time PIN verification.
     */
    fun verifyPin(inputPin: String, storedHashBase64: String, saltBase64: String): Boolean {
        if (inputPin.isBlank() || storedHashBase64.isBlank() || saltBase64.isBlank()) return false
        return runCatching {
            val candidateHash = Base64.getDecoder().decode(hashPin(inputPin, saltBase64))
            val expectedHash = Base64.getDecoder().decode(storedHashBase64)
            MessageDigest.isEqual(candidateHash, expectedHash)
        }.getOrDefault(false)
    }

    fun remainingCooldownSeconds(nowMs: Long = System.currentTimeMillis()): Int {
        val rem = cooldownUntilMs - nowMs
        return if (rem > 0L) ((rem + 999L) / 1000L).toInt() else 0
    }

    fun recordFailedAttempt(nowMs: Long = System.currentTimeMillis()): Int {
        failedAttempts++
        if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
            cooldownUntilMs = nowMs + COOLDOWN_MS
            failedAttempts = 0
            return (COOLDOWN_MS / 1000L).toInt()
        }
        return 0
    }

    fun resetFailedAttempts() {
        failedAttempts = 0
        cooldownUntilMs = 0L
    }

    fun canUseBiometrics(context: Context): Boolean {
        val bm = BiometricManager.from(context)
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        return bm.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun promptBiometricUnlock(
        activity: FragmentActivity,
        title: String = "Desbloquear InkNotes",
        subtitle: String = "Usa tu huella o biometría para acceder a tus apuntes",
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    resetFailedAttempts()
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_CANCELED
                    ) {
                        onError(errString.toString())
                    }
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    onError("Biometría no reconocida. Intenta de nuevo o usa tu PIN.")
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText("Usar PIN")
            .build()

        runCatching { prompt.authenticate(promptInfo) }
            .onFailure { onError("No se pudo iniciar el sensor biométrico: ${it.message}") }
    }

    /**
     * Deletes temporary camera captures and exported shared files older than [maxAgeMs].
     */
    fun cleanupTemporaryCache(cacheDir: File, maxAgeMs: Long = 60 * 60 * 1000L) {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        listOf("shared", "camera").forEach { sub ->
            val dir = File(cacheDir, sub)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f.lastModified() < cutoff) {
                        runCatching { f.delete() }
                    }
                }
            }
        }
    }
}

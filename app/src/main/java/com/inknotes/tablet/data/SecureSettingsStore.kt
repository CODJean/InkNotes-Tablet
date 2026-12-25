package com.inknotes.tablet.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class AppSettings(
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val driveLinkedFolderUri: String = "",
    val driveLinkedFolderName: String = "",
    val driveOAuthAccessToken: String = "",
    val driveOAuthClientId: String = "",
    val driveCloudFolderId: String = "",
    val stylusOnlyDefault: Boolean = false,
    // Security Suite settings
    val appLockEnabled: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",
    val biometricUnlockEnabled: Boolean = true,
    val blockScreenshots: Boolean = false,
    val autoLockImmediately: Boolean = true
) {
    val hasPinConfigured: Boolean get() = pinHash.isNotBlank() && pinSalt.isNotBlank()

    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
        val AVAILABLE_GEMINI_MODELS = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-2.0-flash"
        )
    }
}

class SecureSettingsStore(context: Context) {
    private val prefs: SharedPreferences = createPreferences(context.applicationContext)

    private fun createPreferences(context: Context): SharedPreferences {
        return runCatching {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            context.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun load(): AppSettings = AppSettings(
        geminiApiKey = prefs.getString(KEY_GEMINI_API_KEY, "") ?: "",
        geminiModel = prefs.getString(KEY_GEMINI_MODEL, AppSettings.DEFAULT_GEMINI_MODEL)
            ?: AppSettings.DEFAULT_GEMINI_MODEL,
        driveLinkedFolderUri = prefs.getString(KEY_DRIVE_FOLDER_URI, "") ?: "",
        driveLinkedFolderName = prefs.getString(KEY_DRIVE_FOLDER_NAME, "") ?: "",
        driveOAuthAccessToken = prefs.getString(KEY_DRIVE_OAUTH_TOKEN, "") ?: "",
        driveOAuthClientId = prefs.getString(KEY_DRIVE_CLIENT_ID, "") ?: "",
        driveCloudFolderId = prefs.getString(KEY_DRIVE_CLOUD_FOLDER_ID, "") ?: "",
        stylusOnlyDefault = prefs.getBoolean(KEY_STYLUS_ONLY, false),
        appLockEnabled = prefs.getBoolean(KEY_APP_LOCK_ENABLED, false),
        pinHash = prefs.getString(KEY_PIN_HASH, "") ?: "",
        pinSalt = prefs.getString(KEY_PIN_SALT, "") ?: "",
        biometricUnlockEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true),
        blockScreenshots = prefs.getBoolean(KEY_BLOCK_SCREENSHOTS, false),
        autoLockImmediately = prefs.getBoolean(KEY_AUTO_LOCK_IMMEDIATE, true)
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_GEMINI_API_KEY, settings.geminiApiKey.trim())
            .putString(KEY_GEMINI_MODEL, settings.geminiModel.trim().ifBlank { AppSettings.DEFAULT_GEMINI_MODEL })
            .putString(KEY_DRIVE_FOLDER_URI, settings.driveLinkedFolderUri)
            .putString(KEY_DRIVE_FOLDER_NAME, settings.driveLinkedFolderName)
            .putString(KEY_DRIVE_OAUTH_TOKEN, settings.driveOAuthAccessToken.trim())
            .putString(KEY_DRIVE_CLIENT_ID, settings.driveOAuthClientId.trim())
            .putString(KEY_DRIVE_CLOUD_FOLDER_ID, settings.driveCloudFolderId.trim())
            .putBoolean(KEY_STYLUS_ONLY, settings.stylusOnlyDefault)
            .putBoolean(KEY_APP_LOCK_ENABLED, settings.appLockEnabled)
            .putString(KEY_PIN_HASH, settings.pinHash)
            .putString(KEY_PIN_SALT, settings.pinSalt)
            .putBoolean(KEY_BIOMETRIC_ENABLED, settings.biometricUnlockEnabled)
            .putBoolean(KEY_BLOCK_SCREENSHOTS, settings.blockScreenshots)
            .putBoolean(KEY_AUTO_LOCK_IMMEDIATE, settings.autoLockImmediately)
            .apply()
    }

    fun updateDriveFolder(uri: String, displayName: String) {
        prefs.edit()
            .putString(KEY_DRIVE_FOLDER_URI, uri)
            .putString(KEY_DRIVE_FOLDER_NAME, displayName)
            .apply()
    }

    fun updateDriveCloudFolderId(folderId: String) {
        prefs.edit()
            .putString(KEY_DRIVE_CLOUD_FOLDER_ID, folderId)
            .apply()
    }

    fun updateDriveToken(token: String) {
        prefs.edit()
            .putString(KEY_DRIVE_OAUTH_TOKEN, token.trim())
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "inknotes_secure_prefs"
        private const val FALLBACK_PREFS_NAME = "inknotes_fallback_prefs"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_DRIVE_FOLDER_URI = "drive_folder_uri"
        private const val KEY_DRIVE_FOLDER_NAME = "drive_folder_name"
        private const val KEY_DRIVE_OAUTH_TOKEN = "drive_oauth_token"
        private const val KEY_DRIVE_CLIENT_ID = "drive_client_id"
        private const val KEY_DRIVE_CLOUD_FOLDER_ID = "drive_cloud_folder_id"
        private const val KEY_STYLUS_ONLY = "stylus_only_default"
        private const val KEY_APP_LOCK_ENABLED = "app_lock_enabled"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_BLOCK_SCREENSHOTS = "block_screenshots"
        private const val KEY_AUTO_LOCK_IMMEDIATE = "auto_lock_immediate"
    }
}

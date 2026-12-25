package com.inknotes.tablet.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class AppSettings(
    // Unified Google Sign-In (least-privilege drive.file + optional Gemini AI)
    val googleAccountEmail: String = "",
    val googleAccountName: String = "",
    val googleUseAiScope: Boolean = true,

    // Optional manual Gemini API key (advanced fallback)
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,

    // Google Drive Direct SAF & Cloud API fallback
    val driveLinkedFolderUri: String = "",
    val driveLinkedFolderName: String = "",
    val driveOAuthAccessToken: String = "",
    val driveOAuthClientId: String = "",
    val driveCloudFolderId: String = "",

    // Optional Notion Sync (100% opt-in, disabled by default!)
    val notionSyncEnabled: Boolean = false,
    val notionAutoSyncDefault: Boolean = false,
    val notionToken: String = "",
    val notionWorkspaceName: String = "",
    val notionTargetId: String = "",
    val notionTargetTitle: String = "",
    val notionTargetIsDatabase: Boolean = false,

    // Stylus defaults
    val stylusOnlyDefault: Boolean = false,

    // Security Suite settings
    val appLockEnabled: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",
    val biometricUnlockEnabled: Boolean = true,
    val blockScreenshots: Boolean = false,
    val autoLockImmediately: Boolean = true,

    // Optional End-to-End Encrypted (E2EE) Google Drive backups
    val e2eeBackupEnabled: Boolean = false,
    val e2eeBackupPassphrase: String = ""
) {
    val hasPinConfigured: Boolean get() = pinHash.isNotBlank() && pinSalt.isNotBlank()
    val isGoogleSignedIn: Boolean get() = googleAccountEmail.isNotBlank()
    val hasAiCredentials: Boolean get() = isGoogleSignedIn || driveOAuthAccessToken.isNotBlank() || geminiApiKey.isNotBlank()
    val isNotionConnected: Boolean get() = notionSyncEnabled && notionToken.isNotBlank()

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
        googleAccountEmail = prefs.getString(KEY_GOOGLE_EMAIL, "") ?: "",
        googleAccountName = prefs.getString(KEY_GOOGLE_NAME, "") ?: "",
        googleUseAiScope = prefs.getBoolean(KEY_GOOGLE_AI_SCOPE, true),
        geminiApiKey = prefs.getString(KEY_GEMINI_API_KEY, "") ?: "",
        geminiModel = prefs.getString(KEY_GEMINI_MODEL, AppSettings.DEFAULT_GEMINI_MODEL)
            ?: AppSettings.DEFAULT_GEMINI_MODEL,
        driveLinkedFolderUri = prefs.getString(KEY_DRIVE_FOLDER_URI, "") ?: "",
        driveLinkedFolderName = prefs.getString(KEY_DRIVE_FOLDER_NAME, "") ?: "",
        driveOAuthAccessToken = prefs.getString(KEY_DRIVE_OAUTH_TOKEN, "") ?: "",
        driveOAuthClientId = prefs.getString(KEY_DRIVE_CLIENT_ID, "") ?: "",
        driveCloudFolderId = prefs.getString(KEY_DRIVE_CLOUD_FOLDER_ID, "") ?: "",
        notionSyncEnabled = prefs.getBoolean(KEY_NOTION_ENABLED, false),
        notionAutoSyncDefault = prefs.getBoolean(KEY_NOTION_AUTO_DEFAULT, false),
        notionToken = prefs.getString(KEY_NOTION_TOKEN, "") ?: "",
        notionWorkspaceName = prefs.getString(KEY_NOTION_WORKSPACE, "") ?: "",
        notionTargetId = prefs.getString(KEY_NOTION_TARGET_ID, "") ?: "",
        notionTargetTitle = prefs.getString(KEY_NOTION_TARGET_TITLE, "") ?: "",
        notionTargetIsDatabase = prefs.getBoolean(KEY_NOTION_TARGET_IS_DB, false),
        stylusOnlyDefault = prefs.getBoolean(KEY_STYLUS_ONLY, false),
        appLockEnabled = prefs.getBoolean(KEY_APP_LOCK_ENABLED, false),
        pinHash = prefs.getString(KEY_PIN_HASH, "") ?: "",
        pinSalt = prefs.getString(KEY_PIN_SALT, "") ?: "",
        biometricUnlockEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true),
        blockScreenshots = prefs.getBoolean(KEY_BLOCK_SCREENSHOTS, false),
        autoLockImmediately = prefs.getBoolean(KEY_AUTO_LOCK_IMMEDIATE, true),
        e2eeBackupEnabled = prefs.getBoolean(KEY_E2EE_ENABLED, false),
        e2eeBackupPassphrase = prefs.getString(KEY_E2EE_PASSPHRASE, "") ?: ""
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_GOOGLE_EMAIL, settings.googleAccountEmail.trim())
            .putString(KEY_GOOGLE_NAME, settings.googleAccountName.trim())
            .putBoolean(KEY_GOOGLE_AI_SCOPE, settings.googleUseAiScope)
            .putString(KEY_GEMINI_API_KEY, settings.geminiApiKey.trim())
            .putString(KEY_GEMINI_MODEL, settings.geminiModel.trim().ifBlank { AppSettings.DEFAULT_GEMINI_MODEL })
            .putString(KEY_DRIVE_FOLDER_URI, settings.driveLinkedFolderUri)
            .putString(KEY_DRIVE_FOLDER_NAME, settings.driveLinkedFolderName)
            .putString(KEY_DRIVE_OAUTH_TOKEN, settings.driveOAuthAccessToken.trim())
            .putString(KEY_DRIVE_CLIENT_ID, settings.driveOAuthClientId.trim())
            .putString(KEY_DRIVE_CLOUD_FOLDER_ID, settings.driveCloudFolderId.trim())
            .putBoolean(KEY_NOTION_ENABLED, settings.notionSyncEnabled)
            .putBoolean(KEY_NOTION_AUTO_DEFAULT, settings.notionAutoSyncDefault)
            .putString(KEY_NOTION_TOKEN, settings.notionToken.trim())
            .putString(KEY_NOTION_WORKSPACE, settings.notionWorkspaceName.trim())
            .putString(KEY_NOTION_TARGET_ID, settings.notionTargetId.trim())
            .putString(KEY_NOTION_TARGET_TITLE, settings.notionTargetTitle.trim())
            .putBoolean(KEY_NOTION_TARGET_IS_DB, settings.notionTargetIsDatabase)
            .putBoolean(KEY_STYLUS_ONLY, settings.stylusOnlyDefault)
            .putBoolean(KEY_APP_LOCK_ENABLED, settings.appLockEnabled)
            .putString(KEY_PIN_HASH, settings.pinHash)
            .putString(KEY_PIN_SALT, settings.pinSalt)
            .putBoolean(KEY_BIOMETRIC_ENABLED, settings.biometricUnlockEnabled)
            .putBoolean(KEY_BLOCK_SCREENSHOTS, settings.blockScreenshots)
            .putBoolean(KEY_AUTO_LOCK_IMMEDIATE, settings.autoLockImmediately)
            .putBoolean(KEY_E2EE_ENABLED, settings.e2eeBackupEnabled)
            .putString(KEY_E2EE_PASSPHRASE, settings.e2eeBackupPassphrase)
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

    fun wipeAllCloudSessions() {
        prefs.edit()
            .remove(KEY_GOOGLE_EMAIL)
            .remove(KEY_GOOGLE_NAME)
            .remove(KEY_GEMINI_API_KEY)
            .remove(KEY_DRIVE_OAUTH_TOKEN)
            .remove(KEY_DRIVE_CLOUD_FOLDER_ID)
            .remove(KEY_NOTION_ENABLED)
            .remove(KEY_NOTION_TOKEN)
            .remove(KEY_NOTION_WORKSPACE)
            .remove(KEY_NOTION_TARGET_ID)
            .remove(KEY_NOTION_TARGET_TITLE)
            .remove(KEY_NOTION_TARGET_IS_DB)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "inknotes_secure_prefs"
        private const val FALLBACK_PREFS_NAME = "inknotes_fallback_prefs"
        private const val KEY_GOOGLE_EMAIL = "google_email"
        private const val KEY_GOOGLE_NAME = "google_name"
        private const val KEY_GOOGLE_AI_SCOPE = "google_ai_scope"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_DRIVE_FOLDER_URI = "drive_folder_uri"
        private const val KEY_DRIVE_FOLDER_NAME = "drive_folder_name"
        private const val KEY_DRIVE_OAUTH_TOKEN = "drive_oauth_token"
        private const val KEY_DRIVE_CLIENT_ID = "drive_client_id"
        private const val KEY_DRIVE_CLOUD_FOLDER_ID = "drive_cloud_folder_id"
        private const val KEY_NOTION_ENABLED = "notion_sync_enabled"
        private const val KEY_NOTION_AUTO_DEFAULT = "notion_auto_default"
        private const val KEY_NOTION_TOKEN = "notion_token"
        private const val KEY_NOTION_WORKSPACE = "notion_workspace"
        private const val KEY_NOTION_TARGET_ID = "notion_target_id"
        private const val KEY_NOTION_TARGET_TITLE = "notion_target_title"
        private const val KEY_NOTION_TARGET_IS_DB = "notion_target_is_db"
        private const val KEY_STYLUS_ONLY = "stylus_only_default"
        private const val KEY_APP_LOCK_ENABLED = "app_lock_enabled"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_BLOCK_SCREENSHOTS = "block_screenshots"
        private const val KEY_AUTO_LOCK_IMMEDIATE = "auto_lock_immediate"
        private const val KEY_E2EE_ENABLED = "e2ee_backup_enabled"
        private const val KEY_E2EE_PASSPHRASE = "e2ee_backup_passphrase"
    }
}

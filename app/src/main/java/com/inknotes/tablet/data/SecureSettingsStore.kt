package com.inknotes.tablet.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.inknotes.tablet.model.AppVisualStyle
import com.inknotes.tablet.model.BrushPreset
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.ScribbleSensitivity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class AppSettings(
    // Unified Google Sign-In (least-privilege drive.file + optional Gemini AI)
    val googleAccountEmail: String = "",
    val googleAccountName: String = "",
    val googleAuthMode: String = "",
    val googleUseAiScope: Boolean = true,

    // Optional manual Gemini API key (advanced fallback / quick Google AI Studio activation)
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,

    // Google Drive Direct SAF & Cloud API fallback / OAuth 2.0 PKCE
    val driveLinkedFolderUri: String = "",
    val driveLinkedFolderName: String = "",
    val driveOAuthAccessToken: String = "",
    val driveOAuthClientId: String = "",
    val driveOAuthClientSecret: String = "",
    val googleOAuthRefreshToken: String = "",
    val googleOAuthExpiresAtMs: Long = 0L,
    val driveCloudFolderId: String = "",

    // Optional Notion Sync (100% opt-in, disabled by default!)
    val notionSyncEnabled: Boolean = false,
    val notionAutoSyncDefault: Boolean = false,
    val notionToken: String = "",
    val notionWorkspaceName: String = "",
    val notionTargetId: String = "",
    val notionTargetTitle: String = "",
    val notionTargetIsDatabase: Boolean = false,
    val notionOAuthClientId: String = "",
    val notionOAuthClientSecret: String = "",
    val notionUserEmail: String = "",
    val notionAuthMethod: String = "",

    // Stylus & Writing Studio Pro defaults (Samsung Notes + GoodNotes hybrid)
    val stylusOnlyDefault: Boolean = false,
    val visualStyle: AppVisualStyle = AppVisualStyle.GOODNOTES_CLASSIC,
    val customColorsCsv: String = "",
    val brushPresetsJson: String = "",
    val stabilizationLevel: Float = 0.45f,
    val holdToShapeEnabled: Boolean = true,
    val scribbleToEraseEnabled: Boolean = true,
    val scribbleSensitivity: ScribbleSensitivity = ScribbleSensitivity.LOW,
    val autoStraightHighlighter: Boolean = true,
    val eraseHighlighterOnly: Boolean = false,
    val autoDeselectEraser: Boolean = false,
    val shapeFillEnabled: Boolean = true,

    // Natural Illustrated Toolbar customization & palette paging
    val toolbarOffsetXDp: Float = 0f,
    val toolbarOffsetYDp: Float = 10f,
    val toolbarOrderCsv: String = "",
    val hiddenToolsCsv: String = "",
    val compactToolbar: Boolean = false,
    val showBottomMiniPill: Boolean = true,
    val activePaletteIndex: Int = 0,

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
    val hasDriveCloudOAuth: Boolean
        get() = driveOAuthAccessToken.isNotBlank() ||
            googleOAuthRefreshToken.isNotBlank() ||
            googleAuthMode == "PLAY_SERVICES"
    val hasDriveDirectFolder: Boolean get() = driveLinkedFolderUri.isNotBlank()
    val hasAiCredentials: Boolean get() = geminiApiKey.isNotBlank() || hasDriveCloudOAuth
    val isNotionConnected: Boolean get() = notionSyncEnabled && notionToken.isNotBlank()
    val hasNotionOAuthClient: Boolean
        get() = notionOAuthClientId.isNotBlank() && notionOAuthClientSecret.isNotBlank()

    fun parsedCustomColors(): List<Long> =
        customColorsCsv.split(",").mapNotNull { it.trim().toLongOrNull() }.distinct()

    fun parsedBrushPresets(): List<BrushPreset> {
        if (brushPresetsJson.isBlank()) return DEFAULT_BRUSH_PRESETS
        return runCatching {
            settingsJson.decodeFromString<List<BrushPreset>>(brushPresetsJson)
        }.getOrDefault(DEFAULT_BRUSH_PRESETS).ifEmpty { DEFAULT_BRUSH_PRESETS }
    }

    fun isToolHidden(tool: PenTool): Boolean {
        val canonical = if (tool == PenTool.ERASER_AREA) PenTool.ERASER_STROKE else tool
        return hiddenToolsCsv.split(",").any { it.trim() == canonical.name }
    }

    fun orderedAllTools(): List<PenTool> {
        val parsed = toolbarOrderCsv.split(",")
            .mapNotNull { name -> runCatching { PenTool.valueOf(name.trim()) }.getOrNull() }
            .filter { it != PenTool.ERASER_AREA }
            .distinct()
        return (parsed + DEFAULT_TOOLBAR_ORDER).distinct()
    }

    fun orderedVisibleTools(): List<PenTool> {
        val all = orderedAllTools()
        val hidden = hiddenToolsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        return all.filterNot { hidden.contains(it.name) }.ifEmpty { listOf(PenTool.FOUNTAIN_PEN) }
    }

    companion object {
        val DEFAULT_TOOLBAR_ORDER = listOf(
            PenTool.FOUNTAIN_PEN,
            PenTool.HIGHLIGHTER,
            PenTool.BRUSH_PEN,
            PenTool.PENCIL,
            PenTool.CALLIGRAPHY_PEN,
            PenTool.BALLPOINT_PEN,
            PenTool.SHAPES,
            PenTool.ERASER_STROKE,
            PenTool.LASSO,
            PenTool.TEXT_BOX,
            PenTool.LASER_POINTER
        )
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
        val AVAILABLE_GEMINI_MODELS = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-2.0-flash"
        )
        val settingsJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        val DEFAULT_BRUSH_PRESETS = listOf(
            BrushPreset(id = "preset_fountain_black", tool = PenTool.FOUNTAIN_PEN, colorArgb = 0xFF111827, width = 4.2f, opacity = 1.0f),
            BrushPreset(id = "preset_ballpoint_blue", tool = PenTool.BALLPOINT_PEN, colorArgb = 0xFF1B4FD8, width = 3.2f, opacity = 1.0f),
            BrushPreset(id = "preset_highlighter_yellow", tool = PenTool.HIGHLIGHTER, colorArgb = 0xFFFDE047, width = 28f, opacity = 0.38f)
        )

        fun encodeCustomColors(colors: List<Long>): String = colors.distinct().joinToString(",")
        fun encodeBrushPresets(presets: List<BrushPreset>): String = settingsJson.encodeToString(presets)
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

    fun load(): AppSettings {
        val styleName = prefs.getString(KEY_VISUAL_STYLE, AppVisualStyle.GOODNOTES_CLASSIC.name)
        val style = runCatching { AppVisualStyle.valueOf(styleName ?: "") }
            .getOrDefault(AppVisualStyle.GOODNOTES_CLASSIC)
        return AppSettings(
            googleAccountEmail = prefs.getString(KEY_GOOGLE_EMAIL, "") ?: "",
            googleAccountName = prefs.getString(KEY_GOOGLE_NAME, "") ?: "",
            googleAuthMode = prefs.getString(KEY_GOOGLE_AUTH_MODE, "") ?: "",
            googleUseAiScope = prefs.getBoolean(KEY_GOOGLE_AI_SCOPE, true),
            geminiApiKey = prefs.getString(KEY_GEMINI_API_KEY, "") ?: "",
            geminiModel = prefs.getString(KEY_GEMINI_MODEL, AppSettings.DEFAULT_GEMINI_MODEL)
                ?: AppSettings.DEFAULT_GEMINI_MODEL,
            driveLinkedFolderUri = prefs.getString(KEY_DRIVE_FOLDER_URI, "") ?: "",
            driveLinkedFolderName = prefs.getString(KEY_DRIVE_FOLDER_NAME, "") ?: "",
            driveOAuthAccessToken = prefs.getString(KEY_DRIVE_OAUTH_TOKEN, "") ?: "",
            driveOAuthClientId = prefs.getString(KEY_DRIVE_CLIENT_ID, "") ?: "",
            driveOAuthClientSecret = prefs.getString(KEY_DRIVE_CLIENT_SECRET, "") ?: "",
            googleOAuthRefreshToken = prefs.getString(KEY_GOOGLE_REFRESH_TOKEN, "") ?: "",
            googleOAuthExpiresAtMs = prefs.getLong(KEY_GOOGLE_EXPIRES_AT, 0L),
            driveCloudFolderId = prefs.getString(KEY_DRIVE_CLOUD_FOLDER_ID, "") ?: "",
            notionSyncEnabled = prefs.getBoolean(KEY_NOTION_ENABLED, false),
            notionAutoSyncDefault = prefs.getBoolean(KEY_NOTION_AUTO_DEFAULT, false),
            notionToken = prefs.getString(KEY_NOTION_TOKEN, "") ?: "",
            notionWorkspaceName = prefs.getString(KEY_NOTION_WORKSPACE, "") ?: "",
            notionTargetId = prefs.getString(KEY_NOTION_TARGET_ID, "") ?: "",
            notionTargetTitle = prefs.getString(KEY_NOTION_TARGET_TITLE, "") ?: "",
            notionTargetIsDatabase = prefs.getBoolean(KEY_NOTION_TARGET_IS_DB, false),
            notionOAuthClientId = prefs.getString(KEY_NOTION_OAUTH_CLIENT_ID, "") ?: "",
            notionOAuthClientSecret = prefs.getString(KEY_NOTION_OAUTH_CLIENT_SECRET, "") ?: "",
            notionUserEmail = prefs.getString(KEY_NOTION_USER_EMAIL, "") ?: "",
            notionAuthMethod = prefs.getString(KEY_NOTION_AUTH_METHOD, "") ?: "",
            stylusOnlyDefault = prefs.getBoolean(KEY_STYLUS_ONLY, false),
            visualStyle = style,
            customColorsCsv = prefs.getString(KEY_CUSTOM_COLORS, "") ?: "",
            brushPresetsJson = prefs.getString(KEY_BRUSH_PRESETS, "") ?: "",
            stabilizationLevel = prefs.getFloat(KEY_STABILIZATION, 0.45f).coerceIn(0f, 1f),
            holdToShapeEnabled = prefs.getBoolean(KEY_HOLD_TO_SHAPE, true),
            scribbleToEraseEnabled = prefs.getBoolean(KEY_SCRIBBLE_ERASE, true),
            scribbleSensitivity = runCatching {
                ScribbleSensitivity.valueOf(prefs.getString(KEY_SCRIBBLE_SENSITIVITY, ScribbleSensitivity.LOW.name) ?: "")
            }.getOrDefault(ScribbleSensitivity.LOW),
            autoStraightHighlighter = prefs.getBoolean(KEY_AUTO_STRAIGHT_HL, true),
            eraseHighlighterOnly = prefs.getBoolean(KEY_ERASE_HL_ONLY, false),
            autoDeselectEraser = prefs.getBoolean(KEY_AUTO_DESELECT_ERASER, false),
            shapeFillEnabled = prefs.getBoolean(KEY_SHAPE_FILL_ENABLED, true),
            toolbarOffsetXDp = prefs.getFloat(KEY_TOOLBAR_OFFSET_X, 0f),
            toolbarOffsetYDp = prefs.getFloat(KEY_TOOLBAR_OFFSET_Y, 10f),
            toolbarOrderCsv = prefs.getString(KEY_TOOLBAR_ORDER, "") ?: "",
            hiddenToolsCsv = prefs.getString(KEY_HIDDEN_TOOLS, "") ?: "",
            compactToolbar = prefs.getBoolean(KEY_COMPACT_TOOLBAR, false),
            showBottomMiniPill = prefs.getBoolean(KEY_SHOW_BOTTOM_MINI_PILL, true),
            activePaletteIndex = prefs.getInt(KEY_ACTIVE_PALETTE_INDEX, 0).coerceAtLeast(0),
            appLockEnabled = prefs.getBoolean(KEY_APP_LOCK_ENABLED, false),
            pinHash = prefs.getString(KEY_PIN_HASH, "") ?: "",
            pinSalt = prefs.getString(KEY_PIN_SALT, "") ?: "",
            biometricUnlockEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true),
            blockScreenshots = prefs.getBoolean(KEY_BLOCK_SCREENSHOTS, false),
            autoLockImmediately = prefs.getBoolean(KEY_AUTO_LOCK_IMMEDIATE, true),
            e2eeBackupEnabled = prefs.getBoolean(KEY_E2EE_ENABLED, false),
            e2eeBackupPassphrase = prefs.getString(KEY_E2EE_PASSPHRASE, "") ?: ""
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_GOOGLE_EMAIL, settings.googleAccountEmail.trim())
            .putString(KEY_GOOGLE_NAME, settings.googleAccountName.trim())
            .putString(KEY_GOOGLE_AUTH_MODE, settings.googleAuthMode.trim())
            .putBoolean(KEY_GOOGLE_AI_SCOPE, settings.googleUseAiScope)
            .putString(KEY_GEMINI_API_KEY, settings.geminiApiKey.trim())
            .putString(KEY_GEMINI_MODEL, settings.geminiModel.trim().ifBlank { AppSettings.DEFAULT_GEMINI_MODEL })
            .putString(KEY_DRIVE_FOLDER_URI, settings.driveLinkedFolderUri)
            .putString(KEY_DRIVE_FOLDER_NAME, settings.driveLinkedFolderName)
            .putString(KEY_DRIVE_OAUTH_TOKEN, settings.driveOAuthAccessToken.trim())
            .putString(KEY_DRIVE_CLIENT_ID, settings.driveOAuthClientId.trim())
            .putString(KEY_DRIVE_CLIENT_SECRET, settings.driveOAuthClientSecret.trim())
            .putString(KEY_GOOGLE_REFRESH_TOKEN, settings.googleOAuthRefreshToken.trim())
            .putLong(KEY_GOOGLE_EXPIRES_AT, settings.googleOAuthExpiresAtMs)
            .putString(KEY_DRIVE_CLOUD_FOLDER_ID, settings.driveCloudFolderId.trim())
            .putBoolean(KEY_NOTION_ENABLED, settings.notionSyncEnabled)
            .putBoolean(KEY_NOTION_AUTO_DEFAULT, settings.notionAutoSyncDefault)
            .putString(KEY_NOTION_TOKEN, settings.notionToken.trim())
            .putString(KEY_NOTION_WORKSPACE, settings.notionWorkspaceName.trim())
            .putString(KEY_NOTION_TARGET_ID, settings.notionTargetId.trim())
            .putString(KEY_NOTION_TARGET_TITLE, settings.notionTargetTitle.trim())
            .putBoolean(KEY_NOTION_TARGET_IS_DB, settings.notionTargetIsDatabase)
            .putString(KEY_NOTION_OAUTH_CLIENT_ID, settings.notionOAuthClientId.trim())
            .putString(KEY_NOTION_OAUTH_CLIENT_SECRET, settings.notionOAuthClientSecret.trim())
            .putString(KEY_NOTION_USER_EMAIL, settings.notionUserEmail.trim())
            .putString(KEY_NOTION_AUTH_METHOD, settings.notionAuthMethod.trim())
            .putBoolean(KEY_STYLUS_ONLY, settings.stylusOnlyDefault)
            .putString(KEY_VISUAL_STYLE, settings.visualStyle.name)
            .putString(KEY_CUSTOM_COLORS, settings.customColorsCsv)
            .putString(KEY_BRUSH_PRESETS, settings.brushPresetsJson)
            .putFloat(KEY_STABILIZATION, settings.stabilizationLevel.coerceIn(0f, 1f))
            .putBoolean(KEY_HOLD_TO_SHAPE, settings.holdToShapeEnabled)
            .putBoolean(KEY_SCRIBBLE_ERASE, settings.scribbleToEraseEnabled)
            .putString(KEY_SCRIBBLE_SENSITIVITY, settings.scribbleSensitivity.name)
            .putBoolean(KEY_AUTO_STRAIGHT_HL, settings.autoStraightHighlighter)
            .putBoolean(KEY_ERASE_HL_ONLY, settings.eraseHighlighterOnly)
            .putBoolean(KEY_AUTO_DESELECT_ERASER, settings.autoDeselectEraser)
            .putBoolean(KEY_SHAPE_FILL_ENABLED, settings.shapeFillEnabled)
            .putFloat(KEY_TOOLBAR_OFFSET_X, settings.toolbarOffsetXDp)
            .putFloat(KEY_TOOLBAR_OFFSET_Y, settings.toolbarOffsetYDp)
            .putString(KEY_TOOLBAR_ORDER, settings.toolbarOrderCsv)
            .putString(KEY_HIDDEN_TOOLS, settings.hiddenToolsCsv)
            .putBoolean(KEY_COMPACT_TOOLBAR, settings.compactToolbar)
            .putBoolean(KEY_SHOW_BOTTOM_MINI_PILL, settings.showBottomMiniPill)
            .putInt(KEY_ACTIVE_PALETTE_INDEX, settings.activePaletteIndex)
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
            .remove(KEY_GOOGLE_AUTH_MODE)
            .remove(KEY_GEMINI_API_KEY)
            .remove(KEY_DRIVE_OAUTH_TOKEN)
            .remove(KEY_DRIVE_CLIENT_SECRET)
            .remove(KEY_GOOGLE_REFRESH_TOKEN)
            .remove(KEY_GOOGLE_EXPIRES_AT)
            .remove(KEY_DRIVE_CLOUD_FOLDER_ID)
            .remove(KEY_NOTION_ENABLED)
            .remove(KEY_NOTION_TOKEN)
            .remove(KEY_NOTION_WORKSPACE)
            .remove(KEY_NOTION_TARGET_ID)
            .remove(KEY_NOTION_TARGET_TITLE)
            .remove(KEY_NOTION_TARGET_IS_DB)
            .remove(KEY_NOTION_OAUTH_CLIENT_ID)
            .remove(KEY_NOTION_OAUTH_CLIENT_SECRET)
            .remove(KEY_NOTION_USER_EMAIL)
            .remove(KEY_NOTION_AUTH_METHOD)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "inknotes_secure_prefs"
        private const val FALLBACK_PREFS_NAME = "inknotes_fallback_prefs"
        private const val KEY_GOOGLE_EMAIL = "google_email"
        private const val KEY_GOOGLE_NAME = "google_name"
        private const val KEY_GOOGLE_AUTH_MODE = "google_auth_mode"
        private const val KEY_GOOGLE_AI_SCOPE = "google_ai_scope"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_DRIVE_FOLDER_URI = "drive_folder_uri"
        private const val KEY_DRIVE_FOLDER_NAME = "drive_folder_name"
        private const val KEY_DRIVE_OAUTH_TOKEN = "drive_oauth_token"
        private const val KEY_DRIVE_CLIENT_ID = "drive_client_id"
        private const val KEY_DRIVE_CLIENT_SECRET = "drive_client_secret"
        private const val KEY_GOOGLE_REFRESH_TOKEN = "google_refresh_token"
        private const val KEY_GOOGLE_EXPIRES_AT = "google_expires_at_ms"
        private const val KEY_DRIVE_CLOUD_FOLDER_ID = "drive_cloud_folder_id"
        private const val KEY_NOTION_ENABLED = "notion_sync_enabled"
        private const val KEY_NOTION_AUTO_DEFAULT = "notion_auto_default"
        private const val KEY_NOTION_TOKEN = "notion_token"
        private const val KEY_NOTION_WORKSPACE = "notion_workspace"
        private const val KEY_NOTION_TARGET_ID = "notion_target_id"
        private const val KEY_NOTION_TARGET_TITLE = "notion_target_title"
        private const val KEY_NOTION_TARGET_IS_DB = "notion_target_is_db"
        private const val KEY_NOTION_OAUTH_CLIENT_ID = "notion_oauth_client_id"
        private const val KEY_NOTION_OAUTH_CLIENT_SECRET = "notion_oauth_client_secret"
        private const val KEY_NOTION_USER_EMAIL = "notion_user_email"
        private const val KEY_NOTION_AUTH_METHOD = "notion_auth_method"
        private const val KEY_STYLUS_ONLY = "stylus_only_default"
        private const val KEY_VISUAL_STYLE = "visual_style"
        private const val KEY_CUSTOM_COLORS = "custom_colors_csv"
        private const val KEY_BRUSH_PRESETS = "brush_presets_json"
        private const val KEY_STABILIZATION = "stabilization_level"
        private const val KEY_HOLD_TO_SHAPE = "hold_to_shape"
        private const val KEY_SCRIBBLE_ERASE = "scribble_to_erase"
        private const val KEY_SCRIBBLE_SENSITIVITY = "scribble_sensitivity"
        private const val KEY_AUTO_STRAIGHT_HL = "auto_straight_hl"
        private const val KEY_ERASE_HL_ONLY = "erase_hl_only"
        private const val KEY_AUTO_DESELECT_ERASER = "auto_deselect_eraser"
        private const val KEY_SHAPE_FILL_ENABLED = "shape_fill_enabled"
        private const val KEY_TOOLBAR_OFFSET_X = "toolbar_offset_x_dp"
        private const val KEY_TOOLBAR_OFFSET_Y = "toolbar_offset_y_dp"
        private const val KEY_TOOLBAR_ORDER = "toolbar_order_csv"
        private const val KEY_HIDDEN_TOOLS = "hidden_tools_csv"
        private const val KEY_COMPACT_TOOLBAR = "compact_toolbar"
        private const val KEY_SHOW_BOTTOM_MINI_PILL = "show_bottom_mini_pill"
        private const val KEY_ACTIVE_PALETTE_INDEX = "active_palette_index"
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

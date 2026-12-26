package com.inknotes.tablet.ui

import android.app.Application
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.inknotes.tablet.ai.GeminiPdfSummarizer
import com.inknotes.tablet.ai.SummaryResult
import com.inknotes.tablet.ai.SummaryScope
import com.inknotes.tablet.ai.SummaryStyle
import com.inknotes.tablet.auth.GoogleAuthManager
import com.inknotes.tablet.auth.LocalOAuthLoopbackServer
import com.inknotes.tablet.auth.OAuthPkceHelper
import com.inknotes.tablet.canvas.PaperRenderer
import com.inknotes.tablet.data.AppSettings
import com.inknotes.tablet.data.NotebookRepository
import com.inknotes.tablet.data.SecureSettingsStore
import com.inknotes.tablet.drive.DriveRemoteFile
import com.inknotes.tablet.drive.GoogleDriveManager
import com.inknotes.tablet.model.AppVisualStyle
import com.inknotes.tablet.model.BrushPreset
import com.inknotes.tablet.model.CoverStyle
import com.inknotes.tablet.model.FolderHierarchy
import com.inknotes.tablet.model.FolderItem
import com.inknotes.tablet.model.LibraryIndex
import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.NotebookMeta
import com.inknotes.tablet.model.PageOrientation
import com.inknotes.tablet.model.PaperSize
import com.inknotes.tablet.model.PaperTemplate
import com.inknotes.tablet.model.PaperTone
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.PhotoElement
import com.inknotes.tablet.model.ScribbleSensitivity
import com.inknotes.tablet.model.ShapeKind
import com.inknotes.tablet.model.TextBoxElement
import com.inknotes.tablet.model.UndoSnapshot
import com.inknotes.tablet.model.newId
import com.inknotes.tablet.notion.NotionSyncManager
import com.inknotes.tablet.notion.NotionTarget
import com.inknotes.tablet.pdf.PdfImportExportManager
import com.inknotes.tablet.security.AppSecurityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import kotlin.math.min
import kotlin.math.roundToInt

enum class LibrarySection {
    ALL_DOCS,
    FAVORITES,
    FAVORITE_FOLDERS,
    GOOGLE_DRIVE,
    NOTION
}

data class OpenNotebookTab(
    val meta: NotebookMeta,
    val pages: List<NotePage>,
    val currentPageIndex: Int = 0
)

data class PendingRegionCapture(
    val jpegBytes: ByteArray,
    val widthUnits: Float,
    val heightUnits: Float,
    val sourceRect: RectF
)

data class NotionInAppAuthRequest(
    val authorizeUrl: String,
    val state: String,
    val redirectUri: String,
    val clientId: String,
    val clientSecret: String
)

data class ToolSelectionSnapshot(
    val activeTool: PenTool = PenTool.FOUNTAIN_PEN,
    val activeStrokeWidth: Float = 4.5f,
    val activeOpacity: Float = 1.0f,
    val previousNonEraserTool: PenTool = PenTool.FOUNTAIN_PEN,
    val previousToolWidth: Float = 4.5f,
    val previousToolOpacity: Float = 1.0f
)

object ToolHistoryTracker {
    fun isEraser(tool: PenTool): Boolean =
        tool == PenTool.ERASER_STROKE || tool == PenTool.ERASER_AREA

    fun defaultWidthFor(tool: PenTool, fallbackWidth: Float): Float = when (tool) {
        PenTool.HIGHLIGHTER -> 28f
        PenTool.BRUSH_PEN -> 8.5f
        PenTool.CALLIGRAPHY_PEN -> 7.0f
        PenTool.PENCIL -> 3.8f
        PenTool.BALLPOINT_PEN -> 3.2f
        PenTool.FOUNTAIN_PEN -> 4.5f
        else -> fallbackWidth
    }

    fun defaultOpacityFor(tool: PenTool): Float = when (tool) {
        PenTool.HIGHLIGHTER -> 0.38f
        PenTool.PENCIL -> 0.85f
        else -> 1.0f
    }

    fun onSelectTool(current: ToolSelectionSnapshot, tool: PenTool): ToolSelectionSnapshot {
        val wasEraser = isEraser(current.activeTool)
        val nextIsEraser = isEraser(tool)
        val newWidth = defaultWidthFor(tool, current.activeStrokeWidth)
        val newOpacity = defaultOpacityFor(tool)
        return when {
            !wasEraser && nextIsEraser -> current.copy(
                activeTool = tool,
                activeStrokeWidth = newWidth,
                activeOpacity = newOpacity,
                previousNonEraserTool = current.activeTool,
                previousToolWidth = current.activeStrokeWidth,
                previousToolOpacity = current.activeOpacity
            )
            wasEraser && nextIsEraser -> current.copy(
                activeTool = tool,
                activeStrokeWidth = newWidth,
                activeOpacity = newOpacity
            )
            else -> current.copy(
                activeTool = tool,
                activeStrokeWidth = newWidth,
                activeOpacity = newOpacity,
                previousNonEraserTool = tool,
                previousToolWidth = newWidth,
                previousToolOpacity = newOpacity
            )
        }
    }

    fun onWidthChanged(current: ToolSelectionSnapshot, width: Float): ToolSelectionSnapshot {
        val clamped = width.coerceIn(0.5f, 60f)
        return if (isEraser(current.activeTool)) {
            current.copy(activeStrokeWidth = clamped)
        } else {
            current.copy(activeStrokeWidth = clamped, previousToolWidth = clamped)
        }
    }

    fun onOpacityChanged(current: ToolSelectionSnapshot, opacity: Float): ToolSelectionSnapshot {
        val clamped = opacity.coerceIn(0.15f, 1.0f)
        return if (isEraser(current.activeTool)) {
            current.copy(activeOpacity = clamped)
        } else {
            current.copy(activeOpacity = clamped, previousToolOpacity = clamped)
        }
    }

    fun restorePreviousNonEraser(current: ToolSelectionSnapshot): ToolSelectionSnapshot {
        if (!isEraser(current.activeTool)) return current
        return current.copy(
            activeTool = current.previousNonEraserTool,
            activeStrokeWidth = current.previousToolWidth,
            activeOpacity = current.previousToolOpacity
        )
    }
}

data class UiState(
    val isLoading: Boolean = true,
    val library: LibraryIndex = LibraryIndex(),
    val selectedSection: LibrarySection = LibrarySection.ALL_DOCS,
    val selectedFolderId: String? = null,
    val searchQuery: String = "",
    val settings: AppSettings = AppSettings(),

    // Multi-document tabs (GoodNotes-style)
    val openTabs: List<OpenNotebookTab> = emptyList(),
    val activeNotebookId: String? = null,
    val isInEditor: Boolean = false,

    // Editor toolbar state
    val isHandwritingEnabled: Boolean = true,
    val isFloatingToolbarHidden: Boolean = false,
    val stylusOnlyMode: Boolean = false,
    val activeTool: PenTool = PenTool.FOUNTAIN_PEN,
    val activeColorArgb: Long = 0xFF111827,
    val activeStrokeWidth: Float = 4.5f,
    val activeOpacity: Float = 1.0f,
    val previousNonEraserTool: PenTool = PenTool.FOUNTAIN_PEN,
    val previousToolWidth: Float = 4.5f,
    val previousToolOpacity: Float = 1.0f,
    val activeEraserWidth: Float = 26f,
    val activeShapeKind: ShapeKind = ShapeKind.RECTANGLE,
    val pageSyncGeneration: Long = 0L,
    val isCaptureMode: Boolean = false,
    val zoomPercent: Int = 100,
    val isPhotoFocused: Boolean = false,
    val selectedElementCount: Int = 0,
    val hasLassoRegion: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,

    // Active page PDF bitmaps
    val pdfBaseBitmap: Bitmap? = null,
    val pdfTileBitmap: Bitmap? = null,
    val pdfTileWorldRect: RectF? = null,

    // AI Summary panel state
    val isAiPanelOpen: Boolean = false,
    val isSummarizing: Boolean = false,
    val aiResult: SummaryResult? = null,
    val aiError: String? = null,

    // Google Drive state
    val isAuthenticatingGoogle: Boolean = false,
    val isSyncingDrive: Boolean = false,
    val driveFiles: List<DriveRemoteFile> = emptyList(),
    val driveStatusMessage: String? = null,

    // Optional Notion Sync state
    val isSyncingNotion: Boolean = false,
    val notionTargets: List<NotionTarget> = emptyList(),
    val notionStatusMessage: String? = null,
    val notionInAppAuthRequest: NotionInAppAuthRequest? = null,

    // Temporary notifications & overlays
    val toastMessage: String? = null,
    val pendingCapture: PendingRegionCapture? = null,
    val activePhotoId: String? = null,

    // Security runtime state
    val isAppLocked: Boolean = false
) {
    val activeTab: OpenNotebookTab?
        get() = openTabs.firstOrNull { it.meta.id == activeNotebookId }

    val activePage: NotePage?
        get() = activeTab?.let { tab -> tab.pages.getOrNull(tab.currentPageIndex.coerceIn(0, (tab.pages.size - 1).coerceAtLeast(0))) }
}

class AppViewModel(application: Application) : AndroidViewModel(application) {

    val repository = NotebookRepository(application.filesDir)
    val settingsStore = SecureSettingsStore(application)
    val pdfManager = PdfImportExportManager(application, repository)
    val summarizer = GeminiPdfSummarizer()
    val driveManager = GoogleDriveManager(application, repository, pdfManager)
    val notionManager = NotionSyncManager()

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val undoStacks = mutableMapOf<String, ArrayDeque<UndoSnapshot>>()
    private val redoStacks = mutableMapOf<String, ArrayDeque<UndoSnapshot>>()
    private val photoBitmapCache = mutableMapOf<String, Bitmap>()
    private var saveJob: Job? = null
    private var tileJob: Job? = null
    private var notionAutoSyncJob: Job? = null
    private var oauthFlowJob: Job? = null
    private var pendingNotionOAuthContext: NotionInAppAuthRequest? = null

    init {
        viewModelScope.launch {
            val loadedSettings = settingsStore.load()
            val seededLibrary = repository.ensureSeeded()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    library = seededLibrary,
                    settings = loadedSettings,
                    stylusOnlyMode = loadedSettings.stylusOnlyDefault,
                    isAppLocked = loadedSettings.appLockEnabled && loadedSettings.hasPinConfigured
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        oauthFlowJob?.cancel()
        LocalOAuthLoopbackServer.cancelActive()
        pdfManager.close()
        photoBitmapCache.values.forEach { if (!it.isRecycled) it.recycle() }
        photoBitmapCache.clear()
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    // -------------------------------------------------------------------------
    // Library & Folder Navigation
    // -------------------------------------------------------------------------

    fun refreshLibrary() {
        viewModelScope.launch {
            val lib = repository.loadLibraryIndex()
            _uiState.update { it.copy(library = lib) }
        }
    }

    fun selectSection(section: LibrarySection) {
        _uiState.update { it.copy(selectedSection = section, selectedFolderId = null) }
        val s = _uiState.value.settings
        if (section == LibrarySection.GOOGLE_DRIVE && s.hasDriveCloudOAuth) {
            refreshDriveCloudFiles()
        }
    }

    fun selectFolder(folderId: String?) {
        _uiState.update { it.copy(selectedFolderId = folderId, selectedSection = LibrarySection.ALL_DOCS) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun createFolder(
        name: String,
        colorHex: Long,
        parentFolderId: String? = _uiState.value.selectedFolderId
    ) {
        viewModelScope.launch {
            repository.createFolder(name, colorHex, parentFolderId)
            refreshLibrary()
            showToast(if (parentFolderId != null) "Subcarpeta \"$name\" creada." else "Carpeta \"$name\" creada.")
        }
    }

    fun deleteFolder(folder: FolderItem) {
        viewModelScope.launch {
            repository.deleteFolder(folder.id)
            if (_uiState.value.selectedFolderId == folder.id) {
                _uiState.update { it.copy(selectedFolderId = folder.parentFolderId) }
            }
            refreshLibrary()
            showToast("Carpeta eliminada (su contenido se movió un nivel arriba).")
        }
    }

    fun moveFolder(folder: FolderItem, targetParentId: String?) {
        viewModelScope.launch {
            val ok = repository.moveFolder(folder.id, targetParentId)
            if (!ok) {
                showToast("No se puede mover una carpeta dentro de sí misma o una subcarpeta.")
                return@launch
            }
            refreshLibrary()
            val destLabel = if (targetParentId == null) {
                "Raíz (Mis Cuadernos)"
            } else {
                FolderHierarchy.formatFolderPath(_uiState.value.library.folders, targetParentId).ifBlank { "destino" }
            }
            showToast("\"${folder.name}\" movida a $destLabel.")
        }
    }

    fun moveNotebookToFolder(meta: NotebookMeta, targetFolderId: String?) {
        viewModelScope.launch {
            val updated = repository.moveNotebookToFolder(meta.id, targetFolderId)
            if (updated == null) {
                showToast("No se pudo mover el cuaderno.")
                return@launch
            }
            _uiState.update { state ->
                state.copy(
                    openTabs = state.openTabs.map { tab ->
                        if (tab.meta.id == updated.id) tab.copy(meta = updated) else tab
                    }
                )
            }
            refreshLibrary()
            val destLabel = if (targetFolderId == null) {
                "Raíz (Mis Cuadernos)"
            } else {
                FolderHierarchy.formatFolderPath(_uiState.value.library.folders, targetFolderId).ifBlank { "destino" }
            }
            showToast("\"${meta.title}\" movido a $destLabel.")
        }
    }

    fun toggleFolderFavorite(folder: FolderItem) {
        viewModelScope.launch {
            val updated = repository.toggleFolderFavorite(folder.id)
            refreshLibrary()
            if (updated != null) {
                showToast(
                    if (updated.isFavorite) "Carpeta \"${updated.name}\" añadida a Favoritas."
                    else "Carpeta \"${updated.name}\" quitada de Favoritas."
                )
            }
        }
    }

    fun toggleFolderLocked(folder: FolderItem) {
        viewModelScope.launch {
            val settings = _uiState.value.settings
            if (!settings.hasPinConfigured && !folder.isLocked) {
                showToast("Configura primero un PIN en Seguridad para bloquear carpetas.")
                return@launch
            }
            val updated = repository.setFolderLocked(folder.id, !folder.isLocked)
            refreshLibrary()
            if (updated != null) {
                showToast(if (updated.isLocked) "Carpeta bloqueada con PIN/Huella." else "Bloqueo quitado de la carpeta.")
            }
        }
    }

    fun toggleNotebookLocked(meta: NotebookMeta) {
        viewModelScope.launch {
            val settings = _uiState.value.settings
            if (!settings.hasPinConfigured && !meta.isLocked) {
                showToast("Configura primero un PIN en Seguridad para bloquear cuadernos.")
                return@launch
            }
            val updated = repository.setNotebookLocked(meta.id, !meta.isLocked)
            refreshLibrary()
            if (updated != null) {
                _uiState.update { state ->
                    state.copy(
                        openTabs = state.openTabs.map { tab ->
                            if (tab.meta.id == updated.id) tab.copy(meta = updated) else tab
                        }
                    )
                }
                showToast(if (updated.isLocked) "Cuaderno bloqueado con PIN/Huella." else "Bloqueo quitado.")
            }
        }
    }

    fun exportFolderAsPdfZipToStream(
        folder: FolderItem,
        outputStream: OutputStream,
        onDone: (Boolean, String) -> Unit
    ) {
        val lib = _uiState.value.library
        val subtreeIds = FolderHierarchy.collectDescendantFolderIds(lib.folders, folder.id)
        val notebooks = lib.notebooks.filter { it.folderId in subtreeIds }
        if (notebooks.isEmpty()) {
            runCatching { outputStream.close() }
            onDone(false, "La carpeta \"${folder.name}\" no contiene cuadernos.")
            return
        }
        viewModelScope.launch {
            showToast("Exportando ${notebooks.size} PDF(s) en ZIP…")
            runCatching {
                val count = pdfManager.exportFolderAsPdfZip(folder, notebooks, outputStream, lib.folders)
                withContext(Dispatchers.IO) { outputStream.close() }
                onDone(true, "ZIP exportado con $count PDF(s) de \"${folder.name}\".")
            }.onFailure { err ->
                runCatching { outputStream.close() }
                onDone(false, "Error al exportar carpeta ZIP: ${err.message}")
            }
        }
    }

    suspend fun exportFolderToShareZipFile(folder: FolderItem): File? = withContext(Dispatchers.IO) {
        val lib = _uiState.value.library
        val subtreeIds = FolderHierarchy.collectDescendantFolderIds(lib.folders, folder.id)
        val notebooks = lib.notebooks.filter { it.folderId in subtreeIds }
        if (notebooks.isEmpty()) return@withContext null
        val shareDir = File(getApplication<Application>().cacheDir, "shared").apply { mkdirs() }
        val file = File(shareDir, pdfManager.safeFileName("${folder.name}_PDFs", "zip"))
        file.outputStream().use { os ->
            pdfManager.exportFolderAsPdfZip(folder, notebooks, os, lib.folders)
        }
        file
    }

    fun lockAppIfEnabled() {
        val s = _uiState.value.settings
        if (s.appLockEnabled && s.hasPinConfigured && s.autoLockImmediately) {
            _uiState.update { it.copy(isAppLocked = true) }
        }
    }

    fun unlockApp() {
        AppSecurityManager.resetFailedAttempts()
        _uiState.update { it.copy(isAppLocked = false) }
    }

    fun saveSecuritySettings(
        appLockEnabled: Boolean,
        newPin: String?,
        biometricEnabled: Boolean,
        blockScreenshots: Boolean,
        autoLockImmediately: Boolean
    ) {
        val current = _uiState.value.settings
        val (pinHash, pinSalt) = if (!newPin.isNullOrBlank()) {
            val salt = AppSecurityManager.generateSaltBase64()
            val hash = AppSecurityManager.hashPin(newPin, salt)
            hash to salt
        } else {
            current.pinHash to current.pinSalt
        }
        val finalLockEnabled = appLockEnabled && pinHash.isNotBlank() && pinSalt.isNotBlank()
        val updated = current.copy(
            appLockEnabled = finalLockEnabled,
            pinHash = pinHash,
            pinSalt = pinSalt,
            biometricUnlockEnabled = biometricEnabled,
            blockScreenshots = blockScreenshots,
            autoLockImmediately = autoLockImmediately
        )
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
        showToast("Configuración de seguridad guardada.")
    }

    fun disablePinAndLock() {
        val current = _uiState.value.settings
        val updated = current.copy(
            appLockEnabled = false,
            pinHash = "",
            pinSalt = ""
        )
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated, isAppLocked = false) }
        showToast("Bloqueo por PIN desactivado.")
    }

    fun verifyPin(inputPin: String): Boolean {
        val s = _uiState.value.settings
        return AppSecurityManager.verifyPin(inputPin, s.pinHash, s.pinSalt)
    }

    fun createNotebook(
        title: String,
        coverStyle: CoverStyle,
        template: PaperTemplate,
        tone: PaperTone,
        orientation: PageOrientation,
        paperSize: PaperSize = PaperSize.A4,
        openAfter: Boolean = true
    ) {
        viewModelScope.launch {
            val meta = repository.createNotebook(
                title = title,
                folderId = _uiState.value.selectedFolderId,
                coverStyle = coverStyle,
                template = template,
                tone = tone,
                orientation = orientation,
                paperSize = paperSize
            )
            refreshLibrary()
            if (openAfter) openNotebook(meta.id)
        }
    }

    fun toggleFavorite(meta: NotebookMeta) {
        viewModelScope.launch {
            val updated = meta.copy(isFavorite = !meta.isFavorite)
            repository.updateNotebookMeta(updated)
            refreshLibrary()
            _uiState.update { state ->
                state.copy(
                    openTabs = state.openTabs.map { tab ->
                        if (tab.meta.id == updated.id) tab.copy(meta = updated) else tab
                    }
                )
            }
        }
    }

    fun renameNotebook(meta: NotebookMeta, newTitle: String) {
        viewModelScope.launch {
            val trimmed = newTitle.trim()
            if (trimmed.isEmpty()) return@launch
            val updated = meta.copy(title = trimmed)
            repository.updateNotebookMeta(updated)
            refreshLibrary()
            _uiState.update { state ->
                state.copy(
                    openTabs = state.openTabs.map { tab ->
                        if (tab.meta.id == updated.id) tab.copy(meta = updated) else tab
                    }
                )
            }
        }
    }

    fun deleteNotebook(notebookId: String) {
        viewModelScope.launch {
            closeTab(notebookId)
            repository.deleteNotebook(notebookId)
            refreshLibrary()
            showToast("Cuaderno eliminado.")
        }
    }

    // -------------------------------------------------------------------------
    // Multi-Document Tabs & Editor Lifecycle
    // -------------------------------------------------------------------------

    fun openNotebook(notebookId: String) {
        val existing = _uiState.value.openTabs.firstOrNull { it.meta.id == notebookId }
        if (existing != null) {
            _uiState.update {
                it.copy(
                    activeNotebookId = notebookId,
                    isInEditor = true,
                    isPhotoFocused = false,
                    zoomPercent = 100,
                    selectedElementCount = 0,
                    hasLassoRegion = false
                )
            }
            updateUndoRedoFlags()
            loadPdfBaseForActivePage()
            return
        }

        viewModelScope.launch {
            val meta = repository.loadNotebookMeta(notebookId) ?: return@launch
            val pages = repository.loadPages(notebookId).ifEmpty {
                listOf(NotePage(pageNumber = 1, template = meta.defaultTemplate, tone = meta.defaultTone))
            }
            val newTab = OpenNotebookTab(meta = meta, pages = pages, currentPageIndex = 0)
            _uiState.update { state ->
                state.copy(
                    openTabs = state.openTabs + newTab,
                    activeNotebookId = notebookId,
                    isInEditor = true,
                    isPhotoFocused = false,
                    zoomPercent = 100,
                    selectedElementCount = 0,
                    hasLassoRegion = false,
                    aiResult = null,
                    aiError = null
                )
            }
            updateUndoRedoFlags()
            loadPdfBaseForActivePage()
        }
    }

    fun returnToLibrary() {
        _uiState.update { it.copy(isInEditor = false, isCaptureMode = false, isAiPanelOpen = false) }
        refreshLibrary()
    }

    fun closeTab(notebookId: String) {
        _uiState.update { state ->
            val remaining = state.openTabs.filterNot { it.meta.id == notebookId }
            val nextActive = when {
                state.activeNotebookId != notebookId -> state.activeNotebookId
                remaining.isNotEmpty() -> remaining.last().meta.id
                else -> null
            }
            state.copy(
                openTabs = remaining,
                activeNotebookId = nextActive,
                isInEditor = if (nextActive == null) false else state.isInEditor,
                pdfBaseBitmap = if (nextActive == null) null else state.pdfBaseBitmap,
                pdfTileBitmap = if (nextActive == null) null else state.pdfTileBitmap
            )
        }
        if (_uiState.value.activeNotebookId != null) {
            updateUndoRedoFlags()
            loadPdfBaseForActivePage()
        }
    }

    fun goToPage(index: Int) {
        val tab = _uiState.value.activeTab ?: return
        val clamped = index.coerceIn(0, (tab.pages.size - 1).coerceAtLeast(0))
        if (clamped == tab.currentPageIndex) return
        _uiState.update { state ->
            state.copy(
                openTabs = state.openTabs.map {
                    if (it.meta.id == tab.meta.id) it.copy(currentPageIndex = clamped) else it
                },
                pdfTileBitmap = null,
                pdfTileWorldRect = null,
                isPhotoFocused = false,
                zoomPercent = 100,
                selectedElementCount = 0,
                hasLassoRegion = false,
                activePhotoId = null
            )
        }
        updateUndoRedoFlags()
        loadPdfBaseForActivePage()
    }

    /**
     * Smoothly updates the active page index when scrolling vertically across stacked pages,
     * preserving the current zoom percent and exact pan position handled by [InkCanvasView].
     */
    fun goToPageFromScroll(delta: Int) {
        val tab = _uiState.value.activeTab ?: return
        val nextIdx = (tab.currentPageIndex + delta).coerceIn(0, (tab.pages.size - 1).coerceAtLeast(0))
        if (nextIdx == tab.currentPageIndex) return
        _uiState.update { state ->
            state.copy(
                openTabs = state.openTabs.map {
                    if (it.meta.id == tab.meta.id) it.copy(currentPageIndex = nextIdx) else it
                },
                pdfTileBitmap = null,
                pdfTileWorldRect = null,
                selectedElementCount = 0,
                hasLassoRegion = false,
                activePhotoId = null
            )
        }
        updateUndoRedoFlags()
        loadPdfBaseForActivePage()
    }

    fun addPage(
        template: PaperTemplate,
        tone: PaperTone,
        paperSize: PaperSize = _uiState.value.activeTab?.meta?.defaultPaperSize ?: PaperSize.A4,
        orientation: PageOrientation = _uiState.value.activeTab?.meta?.orientation ?: PageOrientation.PORTRAIT,
        insertAfterCurrent: Boolean = true
    ) {
        val tab = _uiState.value.activeTab ?: return
        val (w, h) = paperSize.dimensionsFor(orientation)
        val newPage = NotePage(
            id = newId(),
            pageNumber = 1,
            template = template,
            tone = tone,
            paperSize = paperSize,
            isInfiniteBoard = paperSize.isInfinite,
            width = w,
            height = h
        )
        val insertIdx = if (insertAfterCurrent) {
            (tab.currentPageIndex + 1).coerceIn(0, tab.pages.size)
        } else {
            tab.pages.size
        }
        val updatedPages = tab.pages.toMutableList().apply { add(insertIdx, newPage) }
            .mapIndexed { i, p -> p.copy(pageNumber = i + 1) }

        commitPageList(tab.meta.id, updatedPages, insertIdx)
        showToast(if (paperSize.isInfinite) "Pizarra sin final añadida." else "Página ${paperSize.labelEs} añadida.")
    }

    fun updateCurrentPageSetup(
        paperSize: PaperSize,
        orientation: PageOrientation,
        template: PaperTemplate,
        tone: PaperTone
    ) {
        val page = _uiState.value.activePage ?: return
        val (w, h) = paperSize.dimensionsFor(orientation)
        val updated = page.copy(
            paperSize = paperSize,
            isInfiniteBoard = paperSize.isInfinite,
            width = if (page.pdfPageIndex != null) page.width else w,
            height = if (page.pdfPageIndex != null) page.height else h,
            template = template,
            tone = tone
        )
        onPageMutated(updated, pushUndo = true, fromCanvas = false)
        showToast(
            if (paperSize.isInfinite) "Hoja convertida a Pizarra sin final."
            else "Formato actualizado: ${paperSize.labelEs} · ${orientation.label}."
        )
    }

    fun duplicatePage(index: Int) {
        val tab = _uiState.value.activeTab ?: return
        val source = tab.pages.getOrNull(index) ?: return
        val copy = source.copy(id = newId())
        val updatedPages = tab.pages.toMutableList().apply { add(index + 1, copy) }
            .mapIndexed { i, p -> p.copy(pageNumber = i + 1) }
        commitPageList(tab.meta.id, updatedPages, index + 1)
    }

    fun deletePage(index: Int) {
        val tab = _uiState.value.activeTab ?: return
        if (tab.pages.size <= 1) {
            showToast("El cuaderno debe tener al menos una página.")
            return
        }
        val removed = tab.pages.getOrNull(index) ?: return
        val updatedPages = tab.pages.toMutableList().apply { removeAt(index) }
            .mapIndexed { i, p -> p.copy(pageNumber = i + 1) }
        val nextIdx = index.coerceIn(0, updatedPages.lastIndex)
        viewModelScope.launch { repository.deletePageFile(tab.meta.id, removed.id) }
        commitPageList(tab.meta.id, updatedPages, nextIdx)
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        val tab = _uiState.value.activeTab ?: return
        if (fromIndex !in tab.pages.indices || toIndex !in tab.pages.indices || fromIndex == toIndex) return
        val list = tab.pages.toMutableList()
        val moved = list.removeAt(fromIndex)
        list.add(toIndex, moved)
        val renumbered = list.mapIndexed { i, p -> p.copy(pageNumber = i + 1) }
        commitPageList(tab.meta.id, renumbered, toIndex)
    }

    private fun commitPageList(notebookId: String, pages: List<NotePage>, newIndex: Int) {
        _uiState.update { state ->
            state.copy(
                openTabs = state.openTabs.map {
                    if (it.meta.id == notebookId) {
                        it.copy(
                            meta = it.meta.copy(pageCount = pages.size),
                            pages = pages,
                            currentPageIndex = newIndex
                        )
                    } else it
                }
            )
        }
        viewModelScope.launch {
            repository.savePageOrder(notebookId, pages)
            refreshLibrary()
        }
        updateUndoRedoFlags()
        loadPdfBaseForActivePage()
    }

    // -------------------------------------------------------------------------
    // Tool & Handwriting Controls
    // -------------------------------------------------------------------------

    fun toggleHandwriting() {
        _uiState.update { state ->
            val next = !state.isHandwritingEnabled
            state.copy(
                isHandwritingEnabled = next,
                isCaptureMode = if (!next) false else state.isCaptureMode
            )
        }
    }

    fun toggleStylusOnly() {
        val next = !_uiState.value.stylusOnlyMode
        _uiState.update { it.copy(stylusOnlyMode = next) }
        settingsStore.save(_uiState.value.settings.copy(stylusOnlyDefault = next))
        showToast(if (next) "Solo Stylus activo (palma rechazada)" else "Escritura con Stylus y dedo")
    }

    private fun UiState.toolSnapshot() = ToolSelectionSnapshot(
        activeTool = activeTool,
        activeStrokeWidth = activeStrokeWidth,
        activeOpacity = activeOpacity,
        previousNonEraserTool = previousNonEraserTool,
        previousToolWidth = previousToolWidth,
        previousToolOpacity = previousToolOpacity
    )

    fun selectTool(tool: PenTool) {
        _uiState.update { state ->
            val next = ToolHistoryTracker.onSelectTool(state.toolSnapshot(), tool)
            state.copy(
                activeTool = next.activeTool,
                activeStrokeWidth = next.activeStrokeWidth,
                activeOpacity = next.activeOpacity,
                previousNonEraserTool = next.previousNonEraserTool,
                previousToolWidth = next.previousToolWidth,
                previousToolOpacity = next.previousToolOpacity,
                isHandwritingEnabled = true,
                isCaptureMode = false
            )
        }
    }

    fun restorePreviousToolAfterErase() {
        _uiState.update { state ->
            if (!ToolHistoryTracker.isEraser(state.activeTool)) return@update state
            val restored = ToolHistoryTracker.restorePreviousNonEraser(state.toolSnapshot())
            state.copy(
                activeTool = restored.activeTool,
                activeStrokeWidth = restored.activeStrokeWidth,
                activeOpacity = restored.activeOpacity,
                isHandwritingEnabled = true,
                isCaptureMode = false
            )
        }
    }

    fun toggleFloatingToolbarHidden() {
        _uiState.update { it.copy(isFloatingToolbarHidden = !it.isFloatingToolbarHidden) }
    }

    fun setFloatingToolbarHidden(hidden: Boolean) {
        _uiState.update { it.copy(isFloatingToolbarHidden = hidden) }
    }

    fun selectColor(colorArgb: Long) {
        _uiState.update { it.copy(activeColorArgb = colorArgb) }
    }

    fun addCustomColor(colorArgb: Long) {
        val current = _uiState.value.settings
        val list = (listOf(colorArgb) + current.parsedCustomColors()).distinct().take(18)
        val updated = current.copy(customColorsCsv = AppSettings.encodeCustomColors(list))
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated, activeColorArgb = colorArgb) }
    }

    fun removeCustomColor(colorArgb: Long) {
        val current = _uiState.value.settings
        val list = current.parsedCustomColors().filterNot { it == colorArgb }
        val updated = current.copy(customColorsCsv = AppSettings.encodeCustomColors(list))
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun selectStrokeWidth(width: Float) {
        _uiState.update { state ->
            val next = ToolHistoryTracker.onWidthChanged(state.toolSnapshot(), width)
            state.copy(
                activeStrokeWidth = next.activeStrokeWidth,
                previousToolWidth = next.previousToolWidth
            )
        }
    }

    fun selectOpacity(opacity: Float) {
        _uiState.update { state ->
            val next = ToolHistoryTracker.onOpacityChanged(state.toolSnapshot(), opacity)
            state.copy(
                activeOpacity = next.activeOpacity,
                previousToolOpacity = next.previousToolOpacity
            )
        }
    }

    fun selectEraserWidth(width: Float) {
        _uiState.update { it.copy(activeEraserWidth = width.coerceIn(10f, 80f)) }
    }

    fun applyBrushPreset(preset: BrushPreset) {
        _uiState.update { state ->
            val isEraser = ToolHistoryTracker.isEraser(preset.tool)
            state.copy(
                activeTool = preset.tool,
                activeColorArgb = preset.colorArgb,
                activeStrokeWidth = preset.width,
                activeOpacity = preset.opacity,
                previousNonEraserTool = if (isEraser) state.previousNonEraserTool else preset.tool,
                previousToolWidth = if (isEraser) state.previousToolWidth else preset.width,
                previousToolOpacity = if (isEraser) state.previousToolOpacity else preset.opacity,
                isHandwritingEnabled = true,
                isCaptureMode = false
            )
        }
    }

    fun saveCurrentAsBrushPreset() {
        val state = _uiState.value
        val newPreset = BrushPreset(
            tool = state.activeTool,
            colorArgb = state.activeColorArgb,
            width = state.activeStrokeWidth,
            opacity = state.activeOpacity
        )
        val list = (listOf(newPreset) + state.settings.parsedBrushPresets()).take(6)
        val updated = state.settings.copy(brushPresetsJson = AppSettings.encodeBrushPresets(list))
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
        showToast("Pincel guardado en tus favoritos.")
    }

    fun setVisualStyle(style: AppVisualStyle) {
        val updated = _uiState.value.settings.copy(visualStyle = style)
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateStabilizationLevel(level: Float) {
        val updated = _uiState.value.settings.copy(stabilizationLevel = level.coerceIn(0f, 1f))
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateHoldToShape(enabled: Boolean) {
        val updated = _uiState.value.settings.copy(holdToShapeEnabled = enabled)
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateScribbleToErase(enabled: Boolean) {
        val updated = _uiState.value.settings.copy(scribbleToEraseEnabled = enabled)
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateAutoStraightHighlighter(enabled: Boolean) {
        val updated = _uiState.value.settings.copy(autoStraightHighlighter = enabled)
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateEraseHighlighterOnly(enabled: Boolean) {
        val updated = _uiState.value.settings.copy(eraseHighlighterOnly = enabled)
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateAutoDeselectEraser(enabled: Boolean) {
        val updated = _uiState.value.settings.copy(autoDeselectEraser = enabled)
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateScribbleSensitivity(sensitivity: ScribbleSensitivity) {
        val updated = _uiState.value.settings.copy(scribbleSensitivity = sensitivity)
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateShapeFillEnabled(enabled: Boolean) {
        val updated = _uiState.value.settings.copy(shapeFillEnabled = enabled)
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateToolbarOffset(xDp: Float, yDp: Float) {
        val updated = _uiState.value.settings.copy(
            toolbarOffsetXDp = xDp.coerceIn(-480f, 480f),
            toolbarOffsetYDp = yDp.coerceIn(0f, 640f)
        )
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun resetToolbarPosition() {
        val updated = _uiState.value.settings.copy(toolbarOffsetXDp = 0f, toolbarOffsetYDp = 10f)
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun toggleToolVisibility(tool: PenTool) {
        val current = _uiState.value.settings
        val canonical = if (tool == PenTool.ERASER_AREA) PenTool.ERASER_STROKE else tool
        val hidden = current.hiddenToolsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
        if (hidden.contains(canonical.name)) {
            hidden.remove(canonical.name)
        } else {
            if (current.orderedAllTools().size - hidden.size <= 1) {
                showToast("Debe quedar al menos una herramienta visible.")
                return
            }
            hidden.add(canonical.name)
        }
        val updated = current.copy(hiddenToolsCsv = hidden.joinToString(","))
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun moveToolInToolbar(tool: PenTool, direction: Int) {
        val current = _uiState.value.settings
        val order = current.orderedAllTools().toMutableList()
        val idx = order.indexOf(tool)
        if (idx < 0) return
        val newIdx = (idx + direction).coerceIn(0, order.lastIndex)
        if (newIdx == idx) return
        val item = order.removeAt(idx)
        order.add(newIdx, item)
        val updated = current.copy(toolbarOrderCsv = order.joinToString(",") { it.name })
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateToolbarAppearance(compact: Boolean, showBottomMiniPill: Boolean) {
        val updated = _uiState.value.settings.copy(
            compactToolbar = compact,
            showBottomMiniPill = showBottomMiniPill
        )
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun selectActivePalette(index: Int) {
        val updated = _uiState.value.settings.copy(activePaletteIndex = index.coerceIn(0, 7))
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun onActivePhotoChanged(photo: PhotoElement?) {
        _uiState.update { it.copy(activePhotoId = photo?.id) }
    }

    fun clearActivePageInk() {
        val page = _uiState.value.activePage ?: return
        onPageMutated(page.copy(strokes = emptyList(), shapes = emptyList()), pushUndo = true, fromCanvas = false)
        showToast("Trazos de la página limpiados (puedes deshacer).")
    }

    fun selectShapeKind(kind: ShapeKind) {
        _uiState.update { state ->
            state.copy(
                activeShapeKind = kind,
                activeTool = PenTool.SHAPES,
                previousNonEraserTool = PenTool.SHAPES,
                previousToolWidth = state.activeStrokeWidth,
                previousToolOpacity = state.activeOpacity,
                isHandwritingEnabled = true
            )
        }
    }

    fun setCaptureMode(enabled: Boolean) {
        _uiState.update { it.copy(isCaptureMode = enabled) }
    }

    fun onZoomChanged(displayPercent: Int, isPhotoFocused: Boolean) {
        _uiState.update { it.copy(zoomPercent = displayPercent, isPhotoFocused = isPhotoFocused) }
    }

    fun onSelectionChanged(count: Int, hasLassoRegion: Boolean = count > 0) {
        _uiState.update { it.copy(selectedElementCount = count, hasLassoRegion = hasLassoRegion) }
    }

    // -------------------------------------------------------------------------
    // Page Mutation, Undo/Redo, and Autosave
    // -------------------------------------------------------------------------

    fun onPageMutated(updatedPage: NotePage, pushUndo: Boolean, fromCanvas: Boolean = true) {
        val tab = _uiState.value.activeTab ?: return
        val currentPage = tab.pages.getOrNull(tab.currentPageIndex) ?: return

        if (pushUndo) {
            val uStack = undoStacks.getOrPut(currentPage.id) { ArrayDeque() }
            uStack.addLast(UndoSnapshot.from(currentPage))
            while (uStack.size > 40) uStack.removeFirst()
            redoStacks[currentPage.id]?.clear()
        }

        _uiState.update { state ->
            state.copy(
                openTabs = state.openTabs.map { t ->
                    if (t.meta.id == tab.meta.id) {
                        t.copy(pages = t.pages.map { p -> if (p.id == updatedPage.id) updatedPage else p })
                    } else t
                },
                pageSyncGeneration = if (fromCanvas) state.pageSyncGeneration else state.pageSyncGeneration + 1
            )
        }
        updateUndoRedoFlags()

        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(250L)
            repository.savePage(tab.meta.id, updatedPage)
            scheduleNotionAutoSyncIfEligible(tab.meta)
        }
    }

    fun undo() {
        val page = _uiState.value.activePage ?: return
        val tab = _uiState.value.activeTab ?: return
        val uStack = undoStacks[page.id] ?: return
        if (uStack.isEmpty()) return
        val snapshot = uStack.removeLast()
        val rStack = redoStacks.getOrPut(page.id) { ArrayDeque() }
        rStack.addLast(UndoSnapshot.from(page))
        val restored = snapshot.applyTo(page)
        applyRestoredPage(tab.meta.id, restored)
    }

    fun redo() {
        val page = _uiState.value.activePage ?: return
        val tab = _uiState.value.activeTab ?: return
        val rStack = redoStacks[page.id] ?: return
        if (rStack.isEmpty()) return
        val snapshot = rStack.removeLast()
        val uStack = undoStacks.getOrPut(page.id) { ArrayDeque() }
        uStack.addLast(UndoSnapshot.from(page))
        val restored = snapshot.applyTo(page)
        applyRestoredPage(tab.meta.id, restored)
    }

    private fun applyRestoredPage(notebookId: String, restored: NotePage) {
        _uiState.update { state ->
            state.copy(
                openTabs = state.openTabs.map { t ->
                    if (t.meta.id == notebookId) {
                        t.copy(pages = t.pages.map { p -> if (p.id == restored.id) restored else p })
                    } else t
                },
                pageSyncGeneration = state.pageSyncGeneration + 1
            )
        }
        updateUndoRedoFlags()
        viewModelScope.launch { repository.savePage(notebookId, restored) }
    }

    private fun updateUndoRedoFlags() {
        val pageId = _uiState.value.activePage?.id
        _uiState.update {
            it.copy(
                canUndo = pageId != null && (undoStacks[pageId]?.isNotEmpty() == true),
                canRedo = pageId != null && (redoStacks[pageId]?.isNotEmpty() == true)
            )
        }
    }

    // -------------------------------------------------------------------------
    // Text Boxes & Photos / Captures
    // -------------------------------------------------------------------------

    fun upsertTextBox(textBox: TextBoxElement, isNew: Boolean) {
        val page = _uiState.value.activePage ?: return
        val updated = if (isNew) {
            page.copy(textBoxes = page.textBoxes + textBox)
        } else {
            page.copy(textBoxes = page.textBoxes.map { if (it.id == textBox.id) textBox else it })
        }
        onPageMutated(updated, pushUndo = true, fromCanvas = false)
    }

    fun deleteTextBox(id: String) {
        val page = _uiState.value.activePage ?: return
        onPageMutated(page.copy(textBoxes = page.textBoxes.filterNot { it.id == id }), pushUndo = true, fromCanvas = false)
    }

    fun loadPhotoBitmap(photo: PhotoElement): Bitmap? {
        val nbId = _uiState.value.activeNotebookId ?: return null
        val key = "$nbId/${photo.assetFileName}"
        photoBitmapCache[key]?.let { if (!it.isRecycled) return it }
        val bytes = repository.readAssetBytes(nbId, photo.assetFileName) ?: return null
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        photoBitmapCache[key] = bmp
        return bmp
    }

    fun insertPhotoFromBytes(bytes: ByteArray, extension: String = "jpg", caption: String = "") {
        val tab = _uiState.value.activeTab ?: return
        val page = _uiState.value.activePage ?: return
        viewModelScope.launch {
            val fileName = repository.saveAssetBytes(tab.meta.id, extension, bytes)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val imgW = bounds.outWidth.coerceAtLeast(1).toFloat()
            val imgH = bounds.outHeight.coerceAtLeast(1).toFloat()
            val maxW = page.width * 0.68f
            val maxH = page.height * 0.55f
            val scale = min(maxW / imgW, maxH / imgH)
            val placedW = (imgW * scale).coerceAtLeast(180f)
            val placedH = (imgH * scale).coerceAtLeast(120f)
            val photo = PhotoElement(
                assetFileName = fileName,
                x = (page.width - placedW) / 2f,
                y = (page.height - placedH) / 2f,
                width = placedW,
                height = placedH,
                caption = caption
            )
            onPageMutated(page.copy(photos = page.photos + photo), pushUndo = true, fromCanvas = false)
            showToast("Imagen insertada. Toca la foto (en modo Lectura o Lazo) para enfocar hasta 950%.")
        }
    }

    fun insertPhotoFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val bytes = getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("No se pudo leer la imagen.")
                val compressed = compressImageForNotebook(bytes, maxDim = 2200)
                insertPhotoFromBytes(compressed, "jpg")
            }.onFailure {
                showToast("Error al importar imagen: ${it.message}")
            }
        }
    }

    fun insertPhotoFromFile(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val bytes = file.readBytes()
                val compressed = compressImageForNotebook(bytes, maxDim = 2200)
                insertPhotoFromBytes(compressed, "jpg", caption = "Foto")
            }.onFailure {
                showToast("Error al procesar la foto: ${it.message}")
            }
        }
    }

    private fun compressImageForNotebook(rawBytes: ByteArray, maxDim: Int): ByteArray {
        val original = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return rawBytes
        val ratio = maxDim.toFloat() / maxOf(original.width, original.height).coerceAtLeast(1)
        val scaled = if (ratio < 1f) {
            Bitmap.createScaledBitmap(
                original,
                (original.width * ratio).roundToInt().coerceAtLeast(1),
                (original.height * ratio).roundToInt().coerceAtLeast(1),
                true
            )
        } else {
            original
        }
        val out = ByteArrayOutputStream().use { bos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 90, bos)
            bos.toByteArray()
        }
        if (scaled !== original) scaled.recycle()
        original.recycle()
        return out
    }

    fun resizePhoto(photoId: String, scaleFactor: Float) {
        val page = _uiState.value.activePage ?: return
        val updated = page.copy(
            photos = page.photos.map { p ->
                if (p.id == photoId) {
                    val newW = (p.width * scaleFactor).coerceIn(100f, page.width * 0.96f)
                    val newH = (newW * (p.height / p.width.coerceAtLeast(1f))).coerceIn(80f, page.height * 0.96f)
                    val cx = p.x + p.width / 2f
                    val cy = p.y + p.height / 2f
                    p.copy(
                        width = newW,
                        height = newH,
                        x = (cx - newW / 2f).coerceIn(0f, page.width - newW),
                        y = (cy - newH / 2f).coerceIn(0f, page.height - newH)
                    )
                } else p
            }
        )
        onPageMutated(updated, pushUndo = true, fromCanvas = false)
    }

    fun deletePhoto(photoId: String) {
        val page = _uiState.value.activePage ?: return
        _uiState.update { if (it.activePhotoId == photoId) it.copy(activePhotoId = null) else it }
        onPageMutated(page.copy(photos = page.photos.filterNot { it.id == photoId }), pushUndo = true, fromCanvas = false)
    }

    fun cropPhoto(photoId: String, normLeft: Float, normTop: Float, normRight: Float, normBottom: Float) {
        val tab = _uiState.value.activeTab ?: return
        val page = _uiState.value.activePage ?: return
        val photo = page.photos.firstOrNull { it.id == photoId } ?: return
        val l = normLeft.coerceIn(0f, 0.92f)
        val t = normTop.coerceIn(0f, 0.92f)
        val r = normRight.coerceIn(l + 0.08f, 1f)
        val b = normBottom.coerceIn(t + 0.08f, 1f)
        viewModelScope.launch(Dispatchers.IO) {
            val srcBmp = loadPhotoBitmap(photo) ?: return@launch
            val px = (srcBmp.width * l).roundToInt().coerceIn(0, srcBmp.width - 1)
            val py = (srcBmp.height * t).roundToInt().coerceIn(0, srcBmp.height - 1)
            val pw = (srcBmp.width * (r - l)).roundToInt().coerceIn(1, srcBmp.width - px)
            val ph = (srcBmp.height * (b - t)).roundToInt().coerceIn(1, srcBmp.height - py)
            val cropped = Bitmap.createBitmap(srcBmp, px, py, pw, ph)
            val bytes = ByteArrayOutputStream().use { bos ->
                cropped.compress(Bitmap.CompressFormat.JPEG, 92, bos)
                bos.toByteArray()
            }
            if (cropped !== srcBmp) cropped.recycle()
            val newAsset = repository.saveAssetBytes(tab.meta.id, "jpg", bytes)
            val newX = photo.x + photo.width * l
            val newY = photo.y + photo.height * t
            val newW = (photo.width * (r - l)).coerceAtLeast(80f)
            val newH = (photo.height * (b - t)).coerceAtLeast(60f)
            val updatedPage = page.copy(
                photos = page.photos.map {
                    if (it.id == photoId) it.copy(assetFileName = newAsset, x = newX, y = newY, width = newW, height = newH)
                    else it
                }
            )
            withContext(Dispatchers.Main) {
                onPageMutated(updatedPage, pushUndo = true, fromCanvas = false)
                showToast("Foto recortada correctamente.")
            }
        }
    }

    fun rotatePhoto90(photoId: String) {
        val page = _uiState.value.activePage ?: return
        val updated = page.copy(
            photos = page.photos.map { p ->
                if (p.id == photoId) p.copy(rotationDeg = (p.rotationDeg + 90f) % 360f) else p
            }
        )
        onPageMutated(updated, pushUndo = true, fromCanvas = false)
    }

    // -------------------------------------------------------------------------
    // Region Capture (Crop any area of the page/PDF as a reusable photo)
    // -------------------------------------------------------------------------

    fun captureRegion(worldRect: RectF) {
        val page = _uiState.value.activePage ?: return
        val basePdf = _uiState.value.pdfBaseBitmap
        val tilePdf = _uiState.value.pdfTileBitmap
        val tileRect = _uiState.value.pdfTileWorldRect
        _uiState.update { it.copy(isCaptureMode = false, selectedElementCount = 0, hasLassoRegion = false) }
        viewModelScope.launch(Dispatchers.IO) {
            val scale = (1400f / maxOf(worldRect.width(), worldRect.height()).coerceAtLeast(1f))
                .coerceIn(1f, 4f)
            val bmpW = (worldRect.width() * scale).roundToInt().coerceIn(80, 1800)
            val bmpH = (worldRect.height() * scale).roundToInt().coerceIn(80, 1800)
            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.scale(bmpW / worldRect.width(), bmpH / worldRect.height())
            c.translate(-worldRect.left, -worldRect.top)
            PaperRenderer.drawPageBackground(c, page, basePdf, visibleWorldRect = worldRect)
            if (tilePdf != null && !tilePdf.isRecycled && tileRect != null && page.pdfPageIndex != null) {
                c.drawBitmap(tilePdf, null, tileRect, null)
            }
            PaperRenderer.drawPageElements(c, page, ::loadPhotoBitmap)

            val bytes = ByteArrayOutputStream().use { bos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, bos)
                bos.toByteArray()
            }
            bmp.recycle()
            _uiState.update {
                it.copy(
                    pendingCapture = PendingRegionCapture(
                        jpegBytes = bytes,
                        widthUnits = worldRect.width(),
                        heightUnits = worldRect.height(),
                        sourceRect = worldRect
                    )
                )
            }
        }
    }

    fun dismissPendingCapture() {
        _uiState.update { it.copy(pendingCapture = null) }
    }

    fun savePendingCaptureToGallery() {
        val cap = _uiState.value.pendingCapture ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val resolver = getApplication<Application>().contentResolver
                val fileName = "InkNotes_Captura_${System.currentTimeMillis()}.jpg"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/InkNotes")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("No se pudo crear el archivo en la Galería.")
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(cap.jpegBytes)
                } ?: error("No se pudo escribir en la Galería.")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                showToast("Captura guardada en Galería (Imágenes/InkNotes).")
            }.onFailure { err ->
                showToast("Error al guardar en Galería: ${err.message}")
            }
        }
    }

    fun savePendingCaptureToStream(outputStream: OutputStream) {
        val cap = _uiState.value.pendingCapture ?: run {
            runCatching { outputStream.close() }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                outputStream.use { out -> out.write(cap.jpegBytes) }
                showToast("Captura guardada en la carpeta seleccionada.")
            }.onFailure { err ->
                runCatching { outputStream.close() }
                showToast("Error al guardar captura: ${err.message}")
            }
        }
    }

    fun insertPendingCaptureOnCurrentPage() {
        val cap = _uiState.value.pendingCapture ?: return
        dismissPendingCapture()
        insertPhotoFromBytes(cap.jpegBytes, "jpg", caption = "Captura")
    }

    fun insertPendingCaptureOnNewPage() {
        val cap = _uiState.value.pendingCapture ?: return
        val tab = _uiState.value.activeTab ?: return
        dismissPendingCapture()
        viewModelScope.launch {
            val fileName = repository.saveAssetBytes(tab.meta.id, "jpg", cap.jpegBytes)
            val pw = tab.meta.orientation.widthUnits
            val ph = tab.meta.orientation.heightUnits
            val scale = min((pw * 0.90f) / cap.widthUnits, (ph * 0.85f) / cap.heightUnits)
            val w = cap.widthUnits * scale
            val h = cap.heightUnits * scale
            val photo = PhotoElement(
                assetFileName = fileName,
                x = (pw - w) / 2f,
                y = (ph - h) / 2f,
                width = w,
                height = h,
                caption = "Captura"
            )
            val newPage = NotePage(
                id = newId(),
                pageNumber = tab.currentPageIndex + 2,
                template = PaperTemplate.BLANK,
                tone = PaperTone.PURE_WHITE,
                width = pw,
                height = ph,
                photos = listOf(photo)
            )
            val updatedPages = tab.pages.toMutableList()
                .apply { add((tab.currentPageIndex + 1).coerceIn(0, size), newPage) }
                .mapIndexed { i, p -> p.copy(pageNumber = i + 1) }
            commitPageList(tab.meta.id, updatedPages, tab.currentPageIndex + 1)
            showToast("Captura añadida en una nueva página.")
        }
    }

    // -------------------------------------------------------------------------
    // PDF Import, High-Res Zoomed Tile Rendering & PDF Export
    // -------------------------------------------------------------------------

    fun importPdf(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            runCatching {
                val meta = pdfManager.importPdfAsNewNotebook(uri, folderId = _uiState.value.selectedFolderId)
                refreshLibrary()
                openNotebook(meta.id)
                showToast("PDF importado (${meta.pageCount} páginas).")
            }.onFailure { err ->
                showToast("Error al importar PDF: ${err.message}")
            }
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    fun importBundleZip(uri: Uri) {
        viewModelScope.launch {
            val passphrase = _uiState.value.settings.e2eeBackupPassphrase.takeIf { it.isNotBlank() }
            runCatching {
                val meta = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                        repository.importNotebookBundleZip(stream, createCopyIfExists = true, backupPassphrase = passphrase)
                    } ?: error("No se pudo abrir el archivo .inknotes.zip.")
                }
                refreshLibrary()
                openNotebook(meta.id)
                showToast("Cuaderno \"${meta.title}\" importado correctamente.")
            }.onFailure { err ->
                showToast("Error al importar respaldo: ${err.message}")
            }
        }
    }

    private fun loadPdfBaseForActivePage() {
        val tab = _uiState.value.activeTab ?: return
        val page = tab.pages.getOrNull(tab.currentPageIndex) ?: return
        val pdfIdx = page.pdfPageIndex
        if (pdfIdx == null) {
            _uiState.update { it.copy(pdfBaseBitmap = null, pdfTileBitmap = null, pdfTileWorldRect = null) }
            return
        }
        viewModelScope.launch {
            val bmp = pdfManager.renderBasePageBitmap(tab.meta.id, pdfIdx, maxDimensionPx = 1600)
            _uiState.update { it.copy(pdfBaseBitmap = bmp, pdfTileBitmap = null, pdfTileWorldRect = null) }
        }
    }

    fun onViewportSettled(visibleWorldRect: RectF, currentScale: Float) {
        val tab = _uiState.value.activeTab ?: return
        val page = tab.pages.getOrNull(tab.currentPageIndex) ?: return
        val pdfIdx = page.pdfPageIndex ?: return
        if (currentScale < 1.75f) {
            if (_uiState.value.pdfTileBitmap != null) {
                _uiState.update { it.copy(pdfTileBitmap = null, pdfTileWorldRect = null) }
            }
            return
        }
        tileJob?.cancel()
        tileJob = viewModelScope.launch {
            delay(60L)
            val result = pdfManager.renderVisiblePdfTile(
                notebookId = tab.meta.id,
                pdfPageIndex = pdfIdx,
                pageWidthUnits = page.width,
                pageHeightUnits = page.height,
                visibleWorldLeft = visibleWorldRect.left,
                visibleWorldTop = visibleWorldRect.top,
                visibleWorldRight = visibleWorldRect.right,
                visibleWorldBottom = visibleWorldRect.bottom,
                outputMaxPx = 1600
            )
            if (result != null) {
                _uiState.update { it.copy(pdfTileBitmap = result.first, pdfTileWorldRect = result.second) }
            }
        }
    }

    fun exportActiveNotebookPdfToStream(outputStream: OutputStream, onDone: (Boolean, String) -> Unit) {
        val tab = _uiState.value.activeTab ?: return
        viewModelScope.launch {
            runCatching {
                val pages = pdfManager.exportNotebookToPdf(tab.meta.id, outputStream)
                withContext(Dispatchers.IO) { outputStream.close() }
                onDone(true, "PDF exportado ($pages páginas).")
            }.onFailure { err ->
                runCatching { outputStream.close() }
                onDone(false, "Error al exportar PDF: ${err.message}")
            }
        }
    }

    suspend fun exportActiveNotebookToShareFile(): File? = withContext(Dispatchers.IO) {
        val tab = _uiState.value.activeTab ?: return@withContext null
        val shareDir = File(getApplication<Application>().cacheDir, "shared").apply { mkdirs() }
        val file = File(shareDir, pdfManager.safeFileName(tab.meta.title, "pdf"))
        file.outputStream().use { os ->
            pdfManager.exportNotebookToPdf(tab.meta.id, os)
        }
        file
    }

    // -------------------------------------------------------------------------
    // Gemini AI Summarization
    // -------------------------------------------------------------------------

    fun setAiPanelOpen(open: Boolean) {
        _uiState.update { it.copy(isAiPanelOpen = open, aiError = null) }
    }

    fun runAiSummary(
        scope: SummaryScope,
        rangeStart: Int,
        rangeEnd: Int,
        style: SummaryStyle
    ) {
        val tab = _uiState.value.activeTab ?: return
        val settings = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(isSummarizing = true, aiError = null, aiResult = null) }
            runCatching {
                val oauthToken = GoogleAuthManager.getValidAccessToken(
                    context = getApplication(),
                    settings = settings,
                    includeAiScope = true,
                    onTokenRefreshed = ::persistRefreshedGoogleToken
                )
                summarizer.summarizeNotebookPages(
                    apiKey = settings.geminiApiKey,
                    oauthAccessToken = oauthToken,
                    model = settings.geminiModel,
                    notebookId = tab.meta.id,
                    notebookTitle = tab.meta.title,
                    pages = tab.pages,
                    scope = scope,
                    currentPageIndex = tab.currentPageIndex,
                    rangeStart1Based = rangeStart,
                    rangeEnd1Based = rangeEnd,
                    style = style,
                    pdfManager = pdfManager
                )
            }.onSuccess { result ->
                _uiState.update { it.copy(isSummarizing = false, aiResult = result) }
            }.onFailure { err ->
                _uiState.update { it.copy(isSummarizing = false, aiError = err.message ?: "Error al resumir.") }
            }
        }
    }

    fun insertAiSummaryAsNewPage() {
        val result = _uiState.value.aiResult ?: return
        val tab = _uiState.value.activeTab ?: return
        val pw = tab.meta.orientation.widthUnits
        val ph = tab.meta.orientation.heightUnits
        val summaryPage = NotePage(
            id = newId(),
            pageNumber = tab.currentPageIndex + 2,
            template = PaperTemplate.RULED,
            tone = PaperTone.GOODNOTES_CREAM,
            width = pw,
            height = ph,
            textBoxes = listOf(
                TextBoxElement(
                    x = 72f,
                    y = 70f,
                    width = pw - 144f,
                    text = "RESUMEN IA (${result.modelUsed})\n\n${result.text}",
                    fontSizeSp = 18f,
                    colorArgb = 0xFF1E293B,
                    isAiSummary = true
                )
            )
        )
        val updatedPages = tab.pages.toMutableList()
            .apply { add((tab.currentPageIndex + 1).coerceIn(0, size), summaryPage) }
            .mapIndexed { i, p -> p.copy(pageNumber = i + 1) }
        commitPageList(tab.meta.id, updatedPages, tab.currentPageIndex + 1)
        _uiState.update { it.copy(isAiPanelOpen = false) }
        showToast("Resumen IA insertado como nueva página.")
    }

    fun insertAiSummaryOnCurrentPage() {
        val result = _uiState.value.aiResult ?: return
        val page = _uiState.value.activePage ?: return
        val tb = TextBoxElement(
            x = 80f,
            y = 80f,
            width = (page.width * 0.80f).coerceAtLeast(360f),
            text = "RESUMEN IA\n\n${result.text}",
            fontSizeSp = 17f,
            colorArgb = 0xFF1E293B,
            isAiSummary = true
        )
        upsertTextBox(tb, isNew = true)
        _uiState.update { it.copy(isAiPanelOpen = false) }
        showToast("Resumen IA añadido a esta página.")
    }

    // -------------------------------------------------------------------------
    // Settings & Google Drive Sync (SAF + Cloud REST API v3)
    // -------------------------------------------------------------------------

    fun saveSettings(newSettings: AppSettings) {
        settingsStore.save(newSettings)
        _uiState.update {
            it.copy(
                settings = newSettings,
                stylusOnlyMode = newSettings.stylusOnlyDefault
            )
        }
        showToast("Ajustes guardados.")
    }

    fun onDriveFolderLinked(treeUri: Uri) {
        val name = driveManager.resolveTreeDisplayName(treeUri)
        settingsStore.updateDriveFolder(treeUri.toString(), name)
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    driveLinkedFolderUri = treeUri.toString(),
                    driveLinkedFolderName = name
                )
            )
        }
        showToast("Carpeta vinculada: $name")
    }

    // -------------------------------------------------------------------------
    // Unified Google Account, E2EE Backups, Drive Sync & Optional Notion Sync
    // -------------------------------------------------------------------------

    private fun activeBackupPassphrase(): String? {
        val s = _uiState.value.settings
        return if (s.e2eeBackupEnabled && s.e2eeBackupPassphrase.length >= 6) s.e2eeBackupPassphrase else null
    }

    private fun persistRefreshedGoogleToken(newAccessToken: String, newExpiresAtMs: Long) {
        val updated = _uiState.value.settings.copy(
            driveOAuthAccessToken = newAccessToken,
            googleOAuthExpiresAtMs = newExpiresAtMs
        )
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun onGoogleAccountConnected(
        email: String,
        displayName: String,
        accessToken: String?,
        authMode: String = "PLAY_SERVICES"
    ) {
        val current = _uiState.value.settings
        val updated = current.copy(
            googleAccountEmail = email,
            googleAccountName = displayName.ifBlank { OAuthPkceHelper.deriveDisplayNameFromEmail(email) },
            googleAuthMode = authMode,
            driveOAuthAccessToken = accessToken?.takeIf { it.isNotBlank() } ?: current.driveOAuthAccessToken
        )
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
        showToast("Sesión iniciada con Google: $email")
        if (_uiState.value.selectedSection == LibrarySection.GOOGLE_DRIVE && updated.hasDriveCloudOAuth) {
            refreshDriveCloudFiles()
        }
    }

    fun onGoogleDeviceAccountConnected(email: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty()) return
        val current = _uiState.value.settings
        val updated = current.copy(
            googleAccountEmail = cleanEmail,
            googleAccountName = OAuthPkceHelper.deriveDisplayNameFromEmail(cleanEmail),
            googleAuthMode = "DEVICE_ACCOUNT"
        )
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
        showToast("Cuenta Google vinculada: $cleanEmail")
    }

    fun startGooglePkceSignIn(
        clientId: String,
        clientSecret: String,
        openBrowserUrl: (String) -> Unit
    ) {
        val cleanId = clientId.trim()
        val cleanSecret = clientSecret.trim()
        if (cleanId.isEmpty()) {
            showToast("Introduce tu OAuth Client ID de Google (tipo Escritorio / Desktop).")
            return
        }
        val savedClient = _uiState.value.settings.copy(
            driveOAuthClientId = cleanId,
            driveOAuthClientSecret = cleanSecret
        )
        settingsStore.save(savedClient)
        _uiState.update { it.copy(settings = savedClient, isAuthenticatingGoogle = true) }

        oauthFlowJob?.cancel()
        oauthFlowJob = viewModelScope.launch {
            runCatching {
                val loopback = LocalOAuthLoopbackServer.bind(
                    preferredPort = 0,
                    path = OAuthPkceHelper.GOOGLE_LOOPBACK_PATH,
                    useLocalhostHostName = false
                )
                val verifier = OAuthPkceHelper.generateCodeVerifier()
                val challenge = OAuthPkceHelper.computeS256Challenge(verifier)
                val state = OAuthPkceHelper.generateState()
                val authUrl = OAuthPkceHelper.buildGoogleAuthorizeUrl(
                    clientId = cleanId,
                    redirectUri = loopback.redirectUri,
                    state = state,
                    codeChallenge = challenge,
                    includeAiScope = true,
                    loginHint = savedClient.googleAccountEmail
                )
                withContext(Dispatchers.Main) { openBrowserUrl(authUrl) }
                val callbackUri = loopback.awaitCallbackUri()
                val code = OAuthPkceHelper.parseCallbackQuery(callbackUri, state)
                GoogleAuthManager.exchangePkceCode(
                    clientId = cleanId,
                    clientSecret = cleanSecret,
                    code = code,
                    codeVerifier = verifier,
                    redirectUri = loopback.redirectUri
                )
            }.onSuccess { session ->
                val current = _uiState.value.settings
                val updated = current.copy(
                    googleAccountEmail = session.email.ifBlank { current.googleAccountEmail },
                    googleAccountName = session.displayName.ifBlank { current.googleAccountName },
                    googleAuthMode = "OAUTH_PKCE",
                    driveOAuthAccessToken = session.accessToken,
                    googleOAuthRefreshToken = session.refreshToken.ifBlank { current.googleOAuthRefreshToken },
                    googleOAuthExpiresAtMs = session.expiresAtEpochMs
                )
                settingsStore.save(updated)
                _uiState.update { it.copy(settings = updated, isAuthenticatingGoogle = false) }
                showToast("✓ Sesión OAuth de Google activa (${updated.googleAccountEmail}).")
                if (_uiState.value.selectedSection == LibrarySection.GOOGLE_DRIVE) {
                    refreshDriveCloudFiles()
                }
            }.onFailure { err ->
                LocalOAuthLoopbackServer.cancelActive()
                _uiState.update { it.copy(isAuthenticatingGoogle = false) }
                showToast(err.message ?: "No se pudo completar el inicio de sesión OAuth con Google.")
            }
        }
    }

    fun saveQuickGeminiApiKey(rawKey: String) {
        val clean = rawKey.trim()
        if (clean.length < 12) {
            showToast("El portapapeles no contiene una clave de Google AI Studio válida.")
            return
        }
        val updated = _uiState.value.settings.copy(geminiApiKey = clean)
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
        showToast("✓ IA Gemini activada correctamente.")
    }

    fun signOutGoogleAccount() {
        val currentToken = _uiState.value.settings.driveOAuthAccessToken
        oauthFlowJob?.cancel()
        LocalOAuthLoopbackServer.cancelActive()
        viewModelScope.launch {
            GoogleAuthManager.signOutAndRevoke(getApplication(), currentToken)
            val updated = _uiState.value.settings.copy(
                googleAccountEmail = "",
                googleAccountName = "",
                googleAuthMode = "",
                driveOAuthAccessToken = "",
                googleOAuthRefreshToken = "",
                googleOAuthExpiresAtMs = 0L,
                driveCloudFolderId = ""
            )
            settingsStore.save(updated)
            _uiState.update {
                it.copy(
                    settings = updated,
                    isAuthenticatingGoogle = false,
                    driveFiles = emptyList(),
                    driveStatusMessage = null
                )
            }
            showToast("Sesión de Google cerrada y acceso revocado.")
        }
    }

    fun saveE2eeBackupSettings(enabled: Boolean, passphrase: String) {
        val clean = passphrase.trim()
        val finalEnabled = enabled && clean.length >= 6
        val updated = _uiState.value.settings.copy(
            e2eeBackupEnabled = finalEnabled,
            e2eeBackupPassphrase = if (finalEnabled) clean else ""
        )
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
        showToast(if (finalEnabled) "Respaldos cifrados E2EE activados." else "Respaldos E2EE desactivados.")
    }

    fun emergencyWipeAllCloudSessions() {
        val currentToken = _uiState.value.settings.driveOAuthAccessToken
        viewModelScope.launch {
            GoogleAuthManager.signOutAndRevoke(getApplication(), currentToken)
            settingsStore.wipeAllCloudSessions()
            val fresh = settingsStore.load()
            _uiState.update {
                it.copy(
                    settings = fresh,
                    driveFiles = emptyList(),
                    notionTargets = emptyList(),
                    driveStatusMessage = null,
                    notionStatusMessage = null
                )
            }
            showToast("Todas las sesiones y tokens fueron borrados y revocados.")
        }
    }

    fun saveNotionOAuthClientConfig(clientId: String, clientSecret: String) {
        val updated = _uiState.value.settings.copy(
            notionOAuthClientId = clientId.trim(),
            notionOAuthClientSecret = clientSecret.trim()
        )
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun startNotionBrowserOAuth(
        clientId: String,
        clientSecret: String,
        openBrowserUrl: (String) -> Unit
    ) {
        val cleanId = clientId.trim()
        val cleanSecret = clientSecret.trim()
        if (cleanId.isEmpty() || cleanSecret.isEmpty()) {
            showToast("Introduce el OAuth Client ID y Client Secret de tu app pública de Notion.")
            return
        }
        saveNotionOAuthClientConfig(cleanId, cleanSecret)
        _uiState.update { it.copy(isSyncingNotion = true, notionStatusMessage = "Esperando autorización en Notion…", notionInAppAuthRequest = null) }

        oauthFlowJob?.cancel()
        oauthFlowJob = viewModelScope.launch {
            runCatching {
                val loopback = LocalOAuthLoopbackServer.bind(
                    preferredPort = OAuthPkceHelper.NOTION_LOOPBACK_PORT,
                    path = OAuthPkceHelper.NOTION_LOOPBACK_PATH,
                    useLocalhostHostName = true
                )
                val state = OAuthPkceHelper.generateState()
                val authUrl = OAuthPkceHelper.buildNotionAuthorizeUrl(
                    clientId = cleanId,
                    redirectUri = loopback.redirectUri,
                    state = state
                )
                pendingNotionOAuthContext = NotionInAppAuthRequest(
                    authorizeUrl = authUrl,
                    state = state,
                    redirectUri = loopback.redirectUri,
                    clientId = cleanId,
                    clientSecret = cleanSecret
                )
                withContext(Dispatchers.Main) { openBrowserUrl(authUrl) }
                val callbackUri = loopback.awaitCallbackUri()
                val code = OAuthPkceHelper.parseCallbackQuery(callbackUri, state)
                Triple(code, loopback.redirectUri, cleanId to cleanSecret)
            }.onSuccess { (code, redirectUri, creds) ->
                pendingNotionOAuthContext = null
                completeNotionOAuthExchange(creds.first, creds.second, code, redirectUri)
            }.onFailure { err ->
                pendingNotionOAuthContext = null
                LocalOAuthLoopbackServer.cancelActive()
                _uiState.update {
                    it.copy(
                        isSyncingNotion = false,
                        notionStatusMessage = err.message ?: "No se pudo completar el inicio de sesión en Notion."
                    )
                }
            }
        }
    }

    fun startNotionInAppWebViewOAuth(clientId: String, clientSecret: String) {
        val cleanId = clientId.trim()
        val cleanSecret = clientSecret.trim()
        if (cleanId.isEmpty() || cleanSecret.isEmpty()) {
            showToast("Introduce el OAuth Client ID y Client Secret de Notion.")
            return
        }
        saveNotionOAuthClientConfig(cleanId, cleanSecret)
        oauthFlowJob?.cancel()
        LocalOAuthLoopbackServer.cancelActive()
        val state = OAuthPkceHelper.generateState()
        val redirectUri = OAuthPkceHelper.NOTION_LOOPBACK_REDIRECT_URI
        val req = NotionInAppAuthRequest(
            authorizeUrl = OAuthPkceHelper.buildNotionAuthorizeUrl(
                clientId = cleanId,
                redirectUri = redirectUri,
                state = state
            ),
            state = state,
            redirectUri = redirectUri,
            clientId = cleanId,
            clientSecret = cleanSecret
        )
        pendingNotionOAuthContext = req
        _uiState.update { it.copy(notionInAppAuthRequest = req, notionStatusMessage = null) }
    }

    fun dismissNotionInAppWebViewOAuth() {
        pendingNotionOAuthContext = null
        _uiState.update { it.copy(notionInAppAuthRequest = null) }
    }

    fun onNotionWebViewCallbackIntercepted(callbackUrl: String) {
        val req = _uiState.value.notionInAppAuthRequest ?: pendingNotionOAuthContext ?: return
        _uiState.update { it.copy(notionInAppAuthRequest = null, isSyncingNotion = true, notionStatusMessage = "Conectando con Notion…") }
        pendingNotionOAuthContext = null
        viewModelScope.launch {
            runCatching {
                val code = OAuthPkceHelper.parseCallbackQuery(callbackUrl, req.state)
                completeNotionOAuthExchange(req.clientId, req.clientSecret, code, req.redirectUri)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSyncingNotion = false,
                        notionStatusMessage = err.message ?: "Error al validar respuesta de Notion."
                    )
                }
            }
        }
    }

    fun handleNotionDeepLinkCallback(uriString: String) {
        val pending = pendingNotionOAuthContext
        if (pending == null) {
            showToast("Callback de Notion recibido. Inicia sesión desde la pestaña Notion.")
            return
        }
        oauthFlowJob?.cancel()
        LocalOAuthLoopbackServer.cancelActive()
        pendingNotionOAuthContext = null
        _uiState.update { it.copy(notionInAppAuthRequest = null, isSyncingNotion = true) }
        viewModelScope.launch {
            runCatching {
                val code = OAuthPkceHelper.parseCallbackQuery(uriString, pending.state)
                completeNotionOAuthExchange(pending.clientId, pending.clientSecret, code, pending.redirectUri)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSyncingNotion = false,
                        notionStatusMessage = err.message ?: "No se pudo validar el callback de Notion."
                    )
                }
            }
        }
    }

    private suspend fun completeNotionOAuthExchange(
        clientId: String,
        clientSecret: String,
        code: String,
        redirectUri: String
    ) {
        runCatching {
            val session = notionManager.exchangeOAuthCode(clientId, clientSecret, code, redirectUri)
            val targets = notionManager.searchTargets(session.accessToken)
            session to targets
        }.onSuccess { (session, targets) ->
            val current = _uiState.value.settings
            val autoTarget = when {
                !session.duplicatedTemplateId.isNullOrBlank() ->
                    targets.firstOrNull { it.id == session.duplicatedTemplateId }
                current.notionTargetId.isBlank() -> targets.firstOrNull()
                else -> targets.firstOrNull { it.id == current.notionTargetId }
            }
            val updated = current.copy(
                notionSyncEnabled = true,
                notionToken = session.accessToken,
                notionWorkspaceName = session.workspaceName,
                notionUserEmail = session.ownerEmail.ifBlank { session.ownerName },
                notionAuthMethod = "OAUTH",
                notionTargetId = autoTarget?.id ?: current.notionTargetId,
                notionTargetTitle = autoTarget?.title ?: current.notionTargetTitle,
                notionTargetIsDatabase = autoTarget?.isDatabase ?: current.notionTargetIsDatabase
            )
            settingsStore.save(updated)
            _uiState.update {
                it.copy(
                    settings = updated,
                    notionTargets = targets,
                    isSyncingNotion = false,
                    notionStatusMessage = if (targets.isEmpty())
                        "✓ Sesión iniciada en \"${session.workspaceName}\", sin páginas autorizadas aún."
                    else "✓ Sesión iniciada en \"${session.workspaceName}\" (${targets.size} destino(s))."
                )
            }
            showToast("✓ Conectado a Notion (${session.workspaceName}).")
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isSyncingNotion = false,
                    notionStatusMessage = err.message ?: "Error al intercambiar código OAuth con Notion."
                )
            }
        }
    }

    fun updateNotionConfig(enabled: Boolean, token: String, autoSyncDefault: Boolean) {
        val updated = _uiState.value.settings.copy(
            notionSyncEnabled = enabled,
            notionToken = token.trim(),
            notionAutoSyncDefault = autoSyncDefault
        )
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun verifyNotionAndLoadTargets(token: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingNotion = true, notionStatusMessage = null) }
            runCatching {
                val profile = notionManager.verifyConnectionProfile(token)
                val targets = notionManager.searchTargets(token)
                profile to targets
            }.onSuccess { (profile, targets) ->
                val current = _uiState.value.settings
                val autoTarget = if (current.notionTargetId.isBlank()) targets.firstOrNull() else targets.firstOrNull { it.id == current.notionTargetId }
                val updated = current.copy(
                    notionSyncEnabled = true,
                    notionToken = token.trim(),
                    notionWorkspaceName = profile.workspaceName,
                    notionUserEmail = profile.ownerEmail.ifBlank { profile.ownerName },
                    notionAuthMethod = if (current.notionAuthMethod == "OAUTH") "OAUTH" else "INTEGRATION",
                    notionTargetId = autoTarget?.id ?: current.notionTargetId,
                    notionTargetTitle = autoTarget?.title ?: current.notionTargetTitle,
                    notionTargetIsDatabase = autoTarget?.isDatabase ?: current.notionTargetIsDatabase
                )
                settingsStore.save(updated)
                _uiState.update {
                    it.copy(
                        settings = updated,
                        notionTargets = targets,
                        isSyncingNotion = false,
                        notionStatusMessage = if (targets.isEmpty())
                            "Conectado a \"${profile.workspaceName}\", pero aún no compartes páginas/bases de datos con tu integración."
                        else "Conectado a \"${profile.workspaceName}\" (${targets.size} destino(s) encontrado(s))."
                    )
                }
                showToast("✓ Conectado a Notion (${profile.workspaceName}).")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isSyncingNotion = false, notionStatusMessage = err.message ?: "Error al conectar con Notion.")
                }
            }
        }
    }

    fun selectNotionTarget(target: NotionTarget) {
        val updated = _uiState.value.settings.copy(
            notionTargetId = target.id,
            notionTargetTitle = target.title,
            notionTargetIsDatabase = target.isDatabase
        )
        settingsStore.save(updated)
        _uiState.update { it.copy(settings = updated) }
        showToast("Destino Notion seleccionado: ${target.title}")
    }

    fun disconnectNotion() {
        oauthFlowJob?.cancel()
        LocalOAuthLoopbackServer.cancelActive()
        pendingNotionOAuthContext = null
        val updated = _uiState.value.settings.copy(
            notionSyncEnabled = false,
            notionToken = "",
            notionWorkspaceName = "",
            notionUserEmail = "",
            notionAuthMethod = "",
            notionTargetId = "",
            notionTargetTitle = "",
            notionTargetIsDatabase = false
        )
        settingsStore.save(updated)
        _uiState.update {
            it.copy(
                settings = updated,
                notionTargets = emptyList(),
                notionStatusMessage = null,
                notionInAppAuthRequest = null
            )
        }
        showToast("Notion desconectado.")
    }

    fun toggleNotebookNotionAutoSync(meta: NotebookMeta) {
        viewModelScope.launch {
            val updated = meta.copy(notionAutoSync = !meta.notionAutoSync)
            repository.updateNotebookMeta(updated)
            refreshLibrary()
            _uiState.update { state ->
                state.copy(
                    openTabs = state.openTabs.map { t ->
                        if (t.meta.id == updated.id) t.copy(meta = updated) else t
                    }
                )
            }
            showToast(
                if (updated.notionAutoSync) "\"${updated.title}\" se sincronizará automáticamente con Notion."
                else "\"${updated.title}\" vuelve a modo manual en Notion."
            )
        }
    }

    private fun scheduleNotionAutoSyncIfEligible(meta: NotebookMeta) {
        val s = _uiState.value.settings
        if (!NotionSyncManager.shouldAutoSync(s.notionSyncEnabled, s.notionToken, s.notionTargetId, meta.notionAutoSync)) {
            return
        }
        notionAutoSyncJob?.cancel()
        notionAutoSyncJob = viewModelScope.launch {
            delay(8000L)
            syncNotebookToNotion(meta, silent = true)
        }
    }

    fun syncNotebookToNotion(meta: NotebookMeta, silent: Boolean = false) {
        val s = _uiState.value.settings
        if (!s.isNotionConnected) {
            if (!silent) showToast("Conecta primero Notion en la pestaña Notion.")
            return
        }
        if (s.notionTargetId.isBlank()) {
            if (!silent) showToast("Elige una página o base de datos destino en la pestaña Notion.")
            return
        }
        viewModelScope.launch {
            if (!silent) _uiState.update { it.copy(isSyncingNotion = true, notionStatusMessage = null) }
            runCatching {
                val pages = repository.loadPages(meta.id)
                val folderName = FolderHierarchy.formatFolderPath(_uiState.value.library.folders, meta.folderId)
                    .takeIf { it.isNotBlank() }
                val pdfNums = pages.mapNotNull { it.pdfPageIndex?.plus(1) }.sorted()
                val pdfTexts = if (pdfNums.isNotEmpty()) {
                    pdfManager.extractPdfText(meta.id, pdfNums.first(), pdfNums.last())
                } else emptyMap()
                notionManager.syncNotebook(
                    rawToken = s.notionToken,
                    targetId = s.notionTargetId,
                    targetIsDatabase = s.notionTargetIsDatabase,
                    folderName = folderName,
                    meta = meta,
                    pages = pages,
                    pdfTextByPageIndex = pdfTexts
                )
            }.onSuccess { result ->
                val updatedMeta = meta.copy(
                    notionPageId = result.pageId,
                    notionPageUrl = result.url,
                    lastNotionSyncedAt = System.currentTimeMillis()
                )
                repository.updateNotebookMeta(updatedMeta)
                refreshLibrary()
                _uiState.update { state ->
                    state.copy(
                        openTabs = state.openTabs.map { t ->
                            if (t.meta.id == updatedMeta.id) t.copy(meta = updatedMeta) else t
                        },
                        isSyncingNotion = false,
                        notionStatusMessage = result.messageEs
                    )
                }
                if (!silent) showToast(result.messageEs)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isSyncingNotion = false, notionStatusMessage = err.message)
                }
                if (!silent) showToast(err.message ?: "Error al sincronizar con Notion.")
            }
        }
    }

    fun backupActiveToLinkedDriveFolder(alsoExportPdf: Boolean = true) {
        val tab = _uiState.value.activeTab ?: return
        val folderUri = _uiState.value.settings.driveLinkedFolderUri
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingDrive = true, driveStatusMessage = null) }
            runCatching {
                driveManager.backupToLinkedFolder(folderUri, tab.meta, alsoExportPdf, activeBackupPassphrase())
            }.onSuccess { report ->
                refreshLibrary()
                _uiState.update { it.copy(isSyncingDrive = false, driveStatusMessage = report.message) }
                showToast(report.message)
            }.onFailure { err ->
                val msg = err.message ?: "Error al respaldar."
                _uiState.update { it.copy(isSyncingDrive = false, driveStatusMessage = msg) }
                showToast(msg)
            }
        }
    }

    fun syncActiveToDriveCloud(alsoUploadPdf: Boolean = true) {
        val tab = _uiState.value.activeTab ?: return
        val s = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingDrive = true, driveStatusMessage = null) }
            runCatching {
                val liveToken = GoogleAuthManager.getValidAccessToken(
                    context = getApplication(),
                    settings = s,
                    includeAiScope = false,
                    onTokenRefreshed = ::persistRefreshedGoogleToken
                ) ?: error("Inicia sesión OAuth con tu cuenta de Google primero (o vincula una carpeta directa).")
                driveManager.uploadNotebookToCloud(
                    accessToken = liveToken,
                    cachedFolderId = s.driveCloudFolderId,
                    meta = tab.meta,
                    alsoUploadPdf = alsoUploadPdf,
                    backupPassphrase = activeBackupPassphrase()
                )
            }.onSuccess { (folderId, report) ->
                settingsStore.updateDriveCloudFolderId(folderId)
                refreshLibrary()
                val refreshedMeta = repository.loadNotebookMeta(tab.meta.id)
                _uiState.update { state ->
                    state.copy(
                        settings = state.settings.copy(driveCloudFolderId = folderId),
                        openTabs = state.openTabs.map { t ->
                            if (t.meta.id == tab.meta.id && refreshedMeta != null) t.copy(meta = refreshedMeta) else t
                        },
                        isSyncingDrive = false,
                        driveStatusMessage = report.message
                    )
                }
                showToast(report.message)
            }.onFailure { err ->
                val msg = err.message ?: "Error al sincronizar con Google Drive."
                _uiState.update { it.copy(isSyncingDrive = false, driveStatusMessage = msg) }
                showToast(msg)
            }
        }
    }

    fun refreshDriveCloudFiles() {
        val s = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingDrive = true, driveStatusMessage = null) }
            runCatching {
                val liveToken = GoogleAuthManager.getValidAccessToken(
                    context = getApplication(),
                    settings = s,
                    includeAiScope = false,
                    onTokenRefreshed = ::persistRefreshedGoogleToken
                ) ?: error("Configura OAuth de Google (o vincula una carpeta directa) para ver tus archivos en la nube.")
                driveManager.listCloudNotebooks(liveToken, s.driveCloudFolderId)
            }.onSuccess { files ->
                _uiState.update {
                    it.copy(
                        isSyncingDrive = false,
                        driveFiles = files,
                        driveStatusMessage = if (files.isEmpty()) "No hay cuadernos aún en \"${GoogleDriveManager.DRIVE_FOLDER_NAME}\"." else null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isSyncingDrive = false, driveStatusMessage = err.message) }
            }
        }
    }

    fun downloadCloudNotebook(remoteFile: DriveRemoteFile) {
        val s = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingDrive = true) }
            runCatching {
                val liveToken = GoogleAuthManager.getValidAccessToken(
                    context = getApplication(),
                    settings = s,
                    includeAiScope = false,
                    onTokenRefreshed = ::persistRefreshedGoogleToken
                ) ?: error("Inicia sesión OAuth con Google primero.")
                driveManager.downloadAndImportBundle(liveToken, remoteFile.id, activeBackupPassphrase())
            }.onSuccess { imported ->
                refreshLibrary()
                _uiState.update { it.copy(isSyncingDrive = false) }
                openNotebook(imported.id)
                showToast("\"${imported.title}\" descargado de Google Drive.")
            }.onFailure { err ->
                _uiState.update { it.copy(isSyncingDrive = false, driveStatusMessage = err.message) }
                showToast("Error al descargar: ${err.message}")
            }
        }
    }
}

package com.inknotes.tablet

import android.accounts.AccountManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.inknotes.tablet.auth.AuthorizationOutcome
import com.inknotes.tablet.auth.GoogleAuthManager
import com.inknotes.tablet.canvas.InkCanvasView
import com.inknotes.tablet.model.FolderHierarchy
import com.inknotes.tablet.model.FolderItem
import com.inknotes.tablet.model.NotebookMeta
import com.inknotes.tablet.model.PhotoElement
import com.inknotes.tablet.model.TextBoxElement
import com.inknotes.tablet.security.AppSecurityManager
import com.inknotes.tablet.security.DeviceSecurityAuditor
import com.inknotes.tablet.security.UriSecurityValidator
import com.inknotes.tablet.ui.AppViewModel
import com.inknotes.tablet.ui.dialogs.AddPageDialog
import com.inknotes.tablet.ui.dialogs.AiSummaryPanel
import com.inknotes.tablet.ui.dialogs.AppLockOverlay
import com.inknotes.tablet.ui.dialogs.CreateFolderDialog
import com.inknotes.tablet.ui.dialogs.DriveSyncDialog
import com.inknotes.tablet.ui.dialogs.GoogleAccountDialog
import com.inknotes.tablet.ui.dialogs.MoveToFolderDialog
import com.inknotes.tablet.ui.dialogs.NewNotebookDialog
import com.inknotes.tablet.ui.dialogs.NotionInAppWebViewDialog
import com.inknotes.tablet.ui.dialogs.PageSetupDialog
import com.inknotes.tablet.ui.dialogs.PageThumbnailsDialog
import com.inknotes.tablet.ui.dialogs.PhotoActionDialog
import com.inknotes.tablet.ui.dialogs.PhotoCropDialog
import com.inknotes.tablet.ui.dialogs.PinPromptDialog
import com.inknotes.tablet.ui.dialogs.RegionCaptureResultDialog
import com.inknotes.tablet.ui.dialogs.SecuritySettingsDialog
import com.inknotes.tablet.ui.dialogs.SettingsDialog
import com.inknotes.tablet.ui.dialogs.TextBoxEditDialog
import com.inknotes.tablet.ui.editor.AppStylePickerDialog
import com.inknotes.tablet.ui.editor.NotebookEditorScreen
import com.inknotes.tablet.ui.library.LibraryScreen
import com.inknotes.tablet.ui.theme.InkNotesTheme
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : FragmentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onStop() {
        super.onStop()
        viewModel.lockAppIfEnabled()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(incomingIntent: Intent?) {
        if (incomingIntent?.action == Intent.ACTION_VIEW && incomingIntent.data != null) {
            val incoming = incomingIntent.data!!
            when {
                incoming.scheme.equals("inknotes", ignoreCase = true) &&
                    incoming.host.equals("notion-callback", ignoreCase = true) -> {
                    viewModel.handleNotionDeepLinkCallback(incoming.toString())
                }
                incoming.scheme.equals("inknotes", ignoreCase = true) &&
                    incoming.host.equals("auth-complete", ignoreCase = true) -> {
                    // Browser loopback completed; app is simply brought back to foreground
                }
                UriSecurityValidator.validateExternalContentUri(this, incoming) -> {
                    viewModel.importPdf(incoming)
                }
                else -> {
                    viewModel.showToast("Archivo bloqueado por seguridad: solo se permiten PDFs externos válidos (content://).")
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            val state by viewModel.uiState.collectAsState()
            InkNotesTheme(visualStyle = state.settings.visualStyle) {
                val snackbarHostState = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()
                val biometricReady = remember { AppSecurityManager.canUseBiometrics(this@MainActivity) }
                val securityAudit = remember {
                    DeviceSecurityAuditor.audit(this@MainActivity, viewModel.repository.isHardwareVaultActive)
                }

                // Apply or clear FLAG_SECURE dynamically according to Security Settings
                LaunchedEffect(state.settings.blockScreenshots) {
                    if (state.settings.blockScreenshots) {
                        window.setFlags(
                            WindowManager.LayoutParams.FLAG_SECURE,
                            WindowManager.LayoutParams.FLAG_SECURE
                        )
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }

                // Local dialog state
                var showNewNotebookDialog by remember { mutableStateOf(false) }
                var showCreateFolderDialog by remember { mutableStateOf(false) }
                var createFolderParentId by remember { mutableStateOf<String?>(null) }
                var folderToMove by remember { mutableStateOf<FolderItem?>(null) }
                var notebookToMove by remember { mutableStateOf<NotebookMeta?>(null) }
                var showSettingsDialog by remember { mutableStateOf(false) }
                var showSecurityDialog by remember { mutableStateOf(false) }
                var showGoogleAccountDialog by remember { mutableStateOf(false) }
                var showStylePickerDialog by remember { mutableStateOf(false) }
                var showDriveSyncDialog by remember { mutableStateOf(false) }
                var pendingGoogleEmail by remember { mutableStateOf("") }
                var pendingGoogleName by remember { mutableStateOf("") }
                var showThumbnailsDialog by remember { mutableStateOf(false) }
                var showAddPageDialog by remember { mutableStateOf(false) }
                var showPageSetupDialog by remember { mutableStateOf(false) }
                var photoToCrop by remember { mutableStateOf<PhotoElement?>(null) }
                var pendingTextBoxRequest by remember { mutableStateOf<Triple<Float, Float, TextBoxElement?>?>(null) }
                var selectedPhotoForActions by remember { mutableStateOf<PhotoElement?>(null) }
                var activeCanvasView by remember { mutableStateOf<InkCanvasView?>(null) }
                var pendingCameraFile by remember { mutableStateOf<File?>(null) }
                var pendingFolderToZip by remember { mutableStateOf<FolderItem?>(null) }
                var pendingUnlockAction by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

                LaunchedEffect(state.toastMessage) {
                    val msg = state.toastMessage
                    if (!msg.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(msg)
                        viewModel.consumeToast()
                    }
                }

                val importPdfLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri: Uri? ->
                    if (uri != null) viewModel.importPdf(uri)
                }

                val importBundleLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri: Uri? ->
                    if (uri != null) viewModel.importBundleZip(uri)
                }

                val exportPdfLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/pdf")
                ) { uri: Uri? ->
                    if (uri != null) {
                        val os = contentResolver.openOutputStream(uri)
                        if (os != null) {
                            viewModel.exportActiveNotebookPdfToStream(os) { _, msg ->
                                viewModel.showToast(msg)
                            }
                        }
                    }
                }

                val exportFolderZipLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/zip")
                ) { uri: Uri? ->
                    val folder = pendingFolderToZip
                    pendingFolderToZip = null
                    if (uri != null && folder != null) {
                        val os = contentResolver.openOutputStream(uri)
                        if (os != null) {
                            viewModel.exportFolderAsPdfZipToStream(folder, os) { _, msg ->
                                viewModel.showToast(msg)
                            }
                        }
                    }
                }

                val linkDriveFolderLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree()
                ) { uri: Uri? ->
                    if (uri != null) {
                        runCatching {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            )
                        }
                        viewModel.onDriveFolderLinked(uri)
                    }
                }

                val takePictureLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.TakePicture()
                ) { success ->
                    val file = pendingCameraFile
                    if (success && file != null && file.exists()) {
                        viewModel.insertPhotoFromFile(file)
                    }
                }

                val pickPhotoLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia()
                ) { uri: Uri? ->
                    if (uri != null) viewModel.insertPhotoFromUri(uri)
                }

                val saveCaptureFileLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("image/jpeg")
                ) { uri: Uri? ->
                    if (uri != null) {
                        contentResolver.openOutputStream(uri)?.let { os ->
                            viewModel.savePendingCaptureToStream(os)
                        }
                    }
                }

                val googleAuthConsentLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartIntentSenderForResult()
                ) { result ->
                    if (result.resultCode == RESULT_OK && result.data != null) {
                        runCatching {
                            val authResult = Identity.getAuthorizationClient(this@MainActivity)
                                .getAuthorizationResultFromIntent(result.data)
                            viewModel.onGoogleAccountConnected(
                                email = pendingGoogleEmail.ifBlank { "Cuenta Google" },
                                displayName = pendingGoogleName,
                                accessToken = authResult.accessToken
                            )
                        }.onFailure { err ->
                            viewModel.showToast("Error al autorizar permisos de Google: ${err.message}")
                        }
                    } else {
                        viewModel.showToast("Permisos de Google no concedidos.")
                    }
                }

                val deviceGoogleAccountLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    if (result.resultCode == RESULT_OK) {
                        val email = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME).orEmpty()
                        if (email.isNotBlank()) {
                            viewModel.onGoogleDeviceAccountConnected(email)
                            showGoogleAccountDialog = true
                        }
                    }
                }

                fun launchDeviceGoogleAccountPicker() {
                    runCatching {
                        val pickerIntent = AccountManager.newChooseAccountIntent(
                            null,
                            null,
                            arrayOf("com.google"),
                            null,
                            null,
                            null,
                            null
                        )
                        deviceGoogleAccountLauncher.launch(pickerIntent)
                    }.onFailure { err ->
                        viewModel.showToast("No se pudo abrir el selector de cuentas Google: ${err.message}")
                    }
                }

                val googleSignInLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    runCatching {
                        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                        val account = task.getResult(ApiException::class.java)
                        val email = account.email.orEmpty()
                        val displayName = account.displayName.orEmpty()
                        pendingGoogleEmail = email
                        pendingGoogleName = displayName
                        viewModel.onGoogleAccountConnected(email, displayName, null, authMode = "PLAY_SERVICES")
                        scope.launch {
                            when (val auth = GoogleAuthManager.authorizeScopes(this@MainActivity, includeAiScope = true)) {
                                is AuthorizationOutcome.ImmediateToken ->
                                    viewModel.onGoogleAccountConnected(email, displayName, auth.accessToken, authMode = "PLAY_SERVICES")
                                is AuthorizationOutcome.NeedsConsent ->
                                    googleAuthConsentLauncher.launch(IntentSenderRequest.Builder(auth.intentSender).build())
                                is AuthorizationOutcome.Error -> {
                                    if (!auth.isOAuthConfigMissing) {
                                        viewModel.showToast(auth.messageEs)
                                    }
                                }
                            }
                        }
                    }.onFailure { err ->
                        val api = err as? ApiException
                        if (api?.statusCode == 10) {
                            // Zero-error fallback: immediately use Android's native Google account selector
                            launchDeviceGoogleAccountPicker()
                        } else if (api?.statusCode != 12501) {
                            viewModel.showToast("No se pudo iniciar sesión con Google: ${err.message}")
                        }
                    }
                }

                fun openExternalBrowserUrl(url: String) {
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }.onFailure {
                        viewModel.showToast("No se pudo abrir el navegador: ${it.message}")
                    }
                }

                fun startGoogleSignIn() {
                    if (state.settings.driveOAuthClientId.isNotBlank()) {
                        viewModel.startGooglePkceSignIn(
                            clientId = state.settings.driveOAuthClientId,
                            clientSecret = state.settings.driveOAuthClientSecret,
                            openBrowserUrl = ::openExternalBrowserUrl
                        )
                        return
                    }
                    runCatching {
                        googleSignInLauncher.launch(GoogleAuthManager.buildSignInIntent(this@MainActivity, includeAiScope = true))
                    }.onFailure {
                        launchDeviceGoogleAccountPicker()
                    }
                }

                fun launchCameraCapture() {
                    runCatching {
                        val camDir = File(cacheDir, "camera").apply { mkdirs() }
                        val photoFile = File(camDir, "capture_${System.currentTimeMillis()}.jpg")
                        pendingCameraFile = photoFile
                        val uri = FileProvider.getUriForFile(
                            this@MainActivity,
                            "$packageName.fileprovider",
                            photoFile
                        )
                        takePictureLauncher.launch(uri)
                    }.onFailure {
                        viewModel.showToast("No se pudo abrir la cámara: ${it.message}")
                    }
                }

                fun shareActivePdf() {
                    scope.launch {
                        runCatching {
                            val file = viewModel.exportActiveNotebookToShareFile() ?: return@launch
                            val uri = FileProvider.getUriForFile(
                                this@MainActivity,
                                "$packageName.fileprovider",
                                file
                            )
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/pdf"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(Intent.createChooser(shareIntent, "Compartir apuntes en PDF"))
                        }.onFailure {
                            viewModel.showToast("Error al compartir PDF: ${it.message}")
                        }
                    }
                }

                fun shareFolderZip(folder: FolderItem) {
                    scope.launch {
                        runCatching {
                            val file = viewModel.exportFolderToShareZipFile(folder)
                            if (file == null) {
                                viewModel.showToast("La carpeta \"${folder.name}\" está vacía.")
                                return@launch
                            }
                            val uri = FileProvider.getUriForFile(
                                this@MainActivity,
                                "$packageName.fileprovider",
                                file
                            )
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/zip"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(Intent.createChooser(shareIntent, "Compartir ZIP de PDFs (${folder.name})"))
                        }.onFailure {
                            viewModel.showToast("Error al compartir ZIP: ${it.message}")
                        }
                    }
                }

                fun runProtectedIfLocked(isLocked: Boolean, title: String, action: () -> Unit) {
                    if (isLocked && state.settings.hasPinConfigured) {
                        pendingUnlockAction = title to action
                    } else {
                        action()
                    }
                }

                if (state.isAppLocked) {
                    AppLockOverlay(
                        biometricAvailable = biometricReady && state.settings.biometricUnlockEnabled,
                        onVerifyPin = viewModel::verifyPin,
                        onTriggerBiometric = {
                            AppSecurityManager.promptBiometricUnlock(
                                activity = this@MainActivity,
                                onSuccess = { viewModel.unlockApp() },
                                onError = { msg -> viewModel.showToast(msg) }
                            )
                        },
                        onUnlocked = { viewModel.unlockApp() }
                    )
                    return@InkNotesTheme
                }

                Scaffold(
                    snackbarHost = {
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 56.dp)
                        ) { data ->
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Snackbar(
                                    snackbarData = data,
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.widthIn(max = 460.dp)
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        if (state.isInEditor && state.activeTab != null) {
                            NotebookEditorScreen(
                                state = state,
                                photoProvider = { photo -> viewModel.loadPhotoBitmap(photo) },
                                onBackToLibrary = viewModel::returnToLibrary,
                                onSelectTab = viewModel::openNotebook,
                                onCloseTab = viewModel::closeTab,
                                onShowThumbnails = { showThumbnailsDialog = true },
                                onShowAddPage = { showAddPageDialog = true },
                                onShowPageSetup = { showPageSetupDialog = true },
                                onPrevPage = { viewModel.goToPage((state.activeTab?.currentPageIndex ?: 0) - 1) },
                                onNextPage = { viewModel.goToPage((state.activeTab?.currentPageIndex ?: 0) + 1) },
                                onJumpToPage = viewModel::goToPage,
                                onScrollToAdjacentPage = viewModel::goToPageFromScroll,
                                onUndo = viewModel::undo,
                                onRedo = viewModel::redo,
                                onToggleHandwriting = viewModel::toggleHandwriting,
                                onToggleStylusOnly = viewModel::toggleStylusOnly,
                                onSelectTool = viewModel::selectTool,
                                onSelectColor = viewModel::selectColor,
                                onAddCustomColor = viewModel::addCustomColor,
                                onRemoveCustomColor = viewModel::removeCustomColor,
                                onSelectStrokeWidth = viewModel::selectStrokeWidth,
                                onSelectOpacity = viewModel::selectOpacity,
                                onSelectEraserWidth = viewModel::selectEraserWidth,
                                onApplyPreset = viewModel::applyBrushPreset,
                                onSaveFavoritePreset = viewModel::saveCurrentAsBrushPreset,
                                onSelectShapeKind = viewModel::selectShapeKind,
                                onStabilizationChange = viewModel::updateStabilizationLevel,
                                onToggleHoldToShape = viewModel::updateHoldToShape,
                                onToggleScribbleToErase = viewModel::updateScribbleToErase,
                                onSelectScribbleSensitivity = viewModel::updateScribbleSensitivity,
                                onToggleAutoStraightHighlighter = viewModel::updateAutoStraightHighlighter,
                                onToggleEraseHighlighterOnly = viewModel::updateEraseHighlighterOnly,
                                onToggleAutoDeselectEraser = viewModel::updateAutoDeselectEraser,
                                onRestorePreviousTool = viewModel::restorePreviousToolAfterErase,
                                onToggleFloatingToolbarHidden = viewModel::toggleFloatingToolbarHidden,
                                onToggleShapeFill = viewModel::updateShapeFillEnabled,
                                onUpdateToolbarOffset = viewModel::updateToolbarOffset,
                                onResetToolbarPosition = viewModel::resetToolbarPosition,
                                onMoveToolInToolbar = viewModel::moveToolInToolbar,
                                onToggleToolVisibility = viewModel::toggleToolVisibility,
                                onUpdateToolbarAppearance = viewModel::updateToolbarAppearance,
                                onSelectActivePalette = viewModel::selectActivePalette,
                                onClearPageInk = viewModel::clearActivePageInk,
                                onToggleCaptureMode = viewModel::setCaptureMode,
                                onRequestTakePhoto = ::launchCameraCapture,
                                onRequestPickPhoto = {
                                    pickPhotoLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onRequestCropPhoto = { photo -> photoToCrop = photo },
                                onRotatePhoto90 = viewModel::rotatePhoto90,
                                onDeletePhoto = viewModel::deletePhoto,
                                onActivePhotoChanged = viewModel::onActivePhotoChanged,
                                onToggleAiPanel = { viewModel.setAiPanelOpen(!state.isAiPanelOpen) },
                                onRequestExportPdf = {
                                    val title = state.activeTab?.meta?.title ?: "Apuntes"
                                    exportPdfLauncher.launch(viewModel.pdfManager.safeFileName(title, "pdf"))
                                },
                                onRequestSharePdf = ::shareActivePdf,
                                onRequestDriveSync = { showDriveSyncDialog = true },
                                onRequestNotionSync = {
                                    state.activeTab?.meta?.let { viewModel.syncNotebookToNotion(it) }
                                },
                                onToggleNotebookNotionAutoSync = {
                                    state.activeTab?.meta?.let { viewModel.toggleNotebookNotionAutoSync(it) }
                                },
                                onOpenGoogleAccount = { showGoogleAccountDialog = true },
                                onOpenStylePicker = { showStylePickerDialog = true },
                                onOpenSettings = { showSettingsDialog = true },
                                onPageMutated = { page, pushUndo -> viewModel.onPageMutated(page, pushUndo, fromCanvas = true) },
                                onZoomChanged = viewModel::onZoomChanged,
                                onRequestTextBoxAt = { x, y, existing ->
                                    pendingTextBoxRequest = Triple(x, y, existing)
                                },
                                onPhotoTapped = { photo -> selectedPhotoForActions = photo },
                                onRegionCaptured = viewModel::captureRegion,
                                onViewportSettled = viewModel::onViewportSettled,
                                onSelectionChanged = viewModel::onSelectionChanged,
                                onSmartFeedback = viewModel::showToast,
                                onRegisterCanvasRef = { view -> activeCanvasView = view },
                                aiSideSheetContent = {
                                    AiSummaryPanel(
                                        state = state,
                                        onClose = { viewModel.setAiPanelOpen(false) },
                                        onRunSummary = viewModel::runAiSummary,
                                        onInsertAsNewPage = viewModel::insertAiSummaryAsNewPage,
                                        onInsertOnCurrentPage = viewModel::insertAiSummaryOnCurrentPage,
                                        onSignInWithGoogle = ::startGoogleSignIn,
                                        onSaveQuickGeminiKey = viewModel::saveQuickGeminiApiKey,
                                        onOpenSettings = { showSettingsDialog = true }
                                    )
                                }
                            )
                        } else {
                            LibraryScreen(
                                state = state,
                                onSelectSection = viewModel::selectSection,
                                onSelectFolder = viewModel::selectFolder,
                                onRequestOpenFolder = { folder ->
                                    val locked = FolderHierarchy.isEffectivelyLocked(state.library.folders, folder.id)
                                    runProtectedIfLocked(locked, "Abrir carpeta \"${folder.name}\"") {
                                        viewModel.selectFolder(folder.id)
                                    }
                                },
                                onSearchChange = viewModel::updateSearchQuery,
                                onOpenNotebook = { meta ->
                                    runProtectedIfLocked(meta.isLocked, "Abrir \"${meta.title}\"") {
                                        viewModel.openNotebook(meta.id)
                                    }
                                },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onToggleNotebookLocked = viewModel::toggleNotebookLocked,
                                onDeleteNotebook = viewModel::deleteNotebook,
                                onToggleFolderFavorite = viewModel::toggleFolderFavorite,
                                onToggleFolderLocked = viewModel::toggleFolderLocked,
                                onExportFolderPdfZip = { folder ->
                                    val locked = FolderHierarchy.isEffectivelyLocked(state.library.folders, folder.id)
                                    runProtectedIfLocked(locked, "Exportar \"${folder.name}\"") {
                                        val subtreeIds = FolderHierarchy.collectDescendantFolderIds(state.library.folders, folder.id)
                                        val count = state.library.notebooks.count { it.folderId in subtreeIds }
                                        if (count == 0) {
                                            viewModel.showToast("La carpeta \"${folder.name}\" está vacía.")
                                        } else {
                                            pendingFolderToZip = folder
                                            exportFolderZipLauncher.launch(
                                                viewModel.pdfManager.safeFileName("${folder.name}_PDFs", "zip")
                                            )
                                        }
                                    }
                                },
                                onShareFolderPdfZip = { folder ->
                                    val locked = FolderHierarchy.isEffectivelyLocked(state.library.folders, folder.id)
                                    runProtectedIfLocked(locked, "Compartir \"${folder.name}\"") {
                                        shareFolderZip(folder)
                                    }
                                },
                                onDeleteFolder = viewModel::deleteFolder,
                                onRequestMoveFolder = { folder -> folderToMove = folder },
                                onRequestMoveNotebook = { nb -> notebookToMove = nb },
                                onShowNewNotebookDialog = { showNewNotebookDialog = true },
                                onShowCreateFolderDialog = { parentId ->
                                    createFolderParentId = parentId
                                    showCreateFolderDialog = true
                                },
                                onRequestImportPdf = { importPdfLauncher.launch(arrayOf("application/pdf")) },
                                onRequestImportBundle = {
                                    importBundleLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                                },
                                onRequestLinkDriveFolder = { linkDriveFolderLauncher.launch(null) },
                                onOpenGoogleAccount = { showGoogleAccountDialog = true },
                                onOpenStylePicker = { showStylePickerDialog = true },
                                onOpenSecurity = { showSecurityDialog = true },
                                onOpenSettings = { showSettingsDialog = true },
                                onRefreshDriveCloud = viewModel::refreshDriveCloudFiles,
                                onDownloadCloudFile = viewModel::downloadCloudNotebook,
                                onUpdateNotionConfig = viewModel::updateNotionConfig,
                                onStartNotionBrowserOAuth = { id, secret ->
                                    viewModel.startNotionBrowserOAuth(id, secret, ::openExternalBrowserUrl)
                                },
                                onStartNotionInAppOAuth = viewModel::startNotionInAppWebViewOAuth,
                                onSaveNotionOAuthConfig = viewModel::saveNotionOAuthClientConfig,
                                onVerifyNotionAndLoadTargets = viewModel::verifyNotionAndLoadTargets,
                                onSelectNotionTarget = viewModel::selectNotionTarget,
                                onDisconnectNotion = viewModel::disconnectNotion,
                                onToggleNotebookNotionAutoSync = viewModel::toggleNotebookNotionAutoSync,
                                onSyncNotebookToNotion = { meta -> viewModel.syncNotebookToNotion(meta) }
                            )
                        }
                    }
                }

                if (showNewNotebookDialog) {
                    NewNotebookDialog(
                        onDismiss = { showNewNotebookDialog = false },
                        onCreate = { title, cover, template, tone, orientation, paperSize ->
                            showNewNotebookDialog = false
                            viewModel.createNotebook(title, cover, template, tone, orientation, paperSize)
                        }
                    )
                }

                if (showCreateFolderDialog) {
                    val parentPath = FolderHierarchy.formatFolderPath(state.library.folders, createFolderParentId)
                        .takeIf { it.isNotBlank() }
                    CreateFolderDialog(
                        parentFolderPath = parentPath,
                        onDismiss = { showCreateFolderDialog = false },
                        onCreate = { name, colorHex ->
                            viewModel.createFolder(name, colorHex, createFolderParentId)
                        }
                    )
                }

                folderToMove?.let { movingFolder ->
                    MoveToFolderDialog(
                        itemTitle = movingFolder.name,
                        currentFolderId = movingFolder.parentFolderId,
                        folderTree = FolderHierarchy.orderedFolderTree(
                            state.library.folders,
                            excludeSubtreeOf = movingFolder.id
                        ),
                        onSelectDestination = { destId -> viewModel.moveFolder(movingFolder, destId) },
                        onDismiss = { folderToMove = null }
                    )
                }

                notebookToMove?.let { movingNotebook ->
                    MoveToFolderDialog(
                        itemTitle = movingNotebook.title,
                        currentFolderId = movingNotebook.folderId,
                        folderTree = FolderHierarchy.orderedFolderTree(state.library.folders),
                        onSelectDestination = { destId -> viewModel.moveNotebookToFolder(movingNotebook, destId) },
                        onDismiss = { notebookToMove = null }
                    )
                }

                if (showSecurityDialog) {
                    SecuritySettingsDialog(
                        settings = state.settings,
                        canUseBiometrics = biometricReady,
                        auditReport = securityAudit,
                        onDismiss = { showSecurityDialog = false },
                        onSave = viewModel::saveSecuritySettings,
                        onSaveE2eeBackup = viewModel::saveE2eeBackupSettings,
                        onEmergencyWipeSessions = viewModel::emergencyWipeAllCloudSessions,
                        onDisablePin = viewModel::disablePinAndLock
                    )
                }

                if (showStylePickerDialog) {
                    AppStylePickerDialog(
                        currentStyle = state.settings.visualStyle,
                        onSelectStyle = viewModel::setVisualStyle,
                        onDismiss = { showStylePickerDialog = false }
                    )
                }

                if (showGoogleAccountDialog) {
                    GoogleAccountDialog(
                        state = state,
                        apkSha1 = securityAudit.apkSha1Fingerprint,
                        packageName = packageName,
                        onDismiss = { showGoogleAccountDialog = false },
                        onSignInWithGoogle = ::startGoogleSignIn,
                        onChangeDeviceGoogleAccount = ::launchDeviceGoogleAccountPicker,
                        onStartGooglePkceOAuth = { clientId, clientSecret ->
                            viewModel.startGooglePkceSignIn(clientId, clientSecret, ::openExternalBrowserUrl)
                        },
                        onSaveQuickGeminiKey = viewModel::saveQuickGeminiApiKey,
                        onSignOutGoogle = viewModel::signOutGoogleAccount,
                        onLinkDriveFolder = { linkDriveFolderLauncher.launch(null) },
                        onOpenAdvancedSettings = { showSettingsDialog = true }
                    )
                }

                state.notionInAppAuthRequest?.let { authReq ->
                    NotionInAppWebViewDialog(
                        request = authReq,
                        onCallbackIntercepted = viewModel::onNotionWebViewCallbackIntercepted,
                        onFallbackToExternalBrowser = {
                            viewModel.startNotionBrowserOAuth(
                                clientId = authReq.clientId,
                                clientSecret = authReq.clientSecret,
                                openBrowserUrl = ::openExternalBrowserUrl
                            )
                        },
                        onDismiss = viewModel::dismissNotionInAppWebViewOAuth
                    )
                }

                if (showSettingsDialog) {
                    SettingsDialog(
                        settings = state.settings,
                        onDismiss = { showSettingsDialog = false },
                        onSave = viewModel::saveSettings,
                        onLinkDriveFolder = { linkDriveFolderLauncher.launch(null) }
                    )
                }

                if (showDriveSyncDialog) {
                    DriveSyncDialog(
                        state = state,
                        onDismiss = { showDriveSyncDialog = false },
                        onLinkFolder = { linkDriveFolderLauncher.launch(null) },
                        onBackupToLinkedFolder = { viewModel.backupActiveToLinkedDriveFolder(true) },
                        onSyncToCloudApi = { viewModel.syncActiveToDriveCloud(true) },
                        onOpenSettings = { showSettingsDialog = true }
                    )
                }

                pendingUnlockAction?.let { (title, action) ->
                    PinPromptDialog(
                        title = title,
                        biometricAvailable = biometricReady && state.settings.biometricUnlockEnabled,
                        onVerifyPin = viewModel::verifyPin,
                        onTriggerBiometric = {
                            AppSecurityManager.promptBiometricUnlock(
                                activity = this@MainActivity,
                                title = title,
                                onSuccess = {
                                    pendingUnlockAction = null
                                    action()
                                },
                                onError = { msg -> viewModel.showToast(msg) }
                            )
                        },
                        onSuccess = {
                            pendingUnlockAction = null
                            action()
                        },
                        onDismiss = { pendingUnlockAction = null }
                    )
                }

                val currentTab = state.activeTab
                if (showThumbnailsDialog && currentTab != null) {
                    PageThumbnailsDialog(
                        pages = currentTab.pages,
                        currentIndex = currentTab.currentPageIndex,
                        onDismiss = { showThumbnailsDialog = false },
                        onSelectPage = viewModel::goToPage,
                        onDuplicatePage = viewModel::duplicatePage,
                        onDeletePage = viewModel::deletePage,
                        onAddPage = { showAddPageDialog = true }
                    )
                }

                if (showAddPageDialog && currentTab != null) {
                    AddPageDialog(
                        defaultTemplate = currentTab.meta.defaultTemplate,
                        defaultTone = currentTab.meta.defaultTone,
                        defaultPaperSize = currentTab.meta.defaultPaperSize,
                        defaultOrientation = currentTab.meta.orientation,
                        onDismiss = { showAddPageDialog = false },
                        onAdd = { tpl, tone, size, orient -> viewModel.addPage(tpl, tone, size, orient) }
                    )
                }

                if (showPageSetupDialog && state.activePage != null) {
                    PageSetupDialog(
                        currentPage = state.activePage!!,
                        onApply = { size, orient, tpl, tone ->
                            viewModel.updateCurrentPageSetup(size, orient, tpl, tone)
                        },
                        onDismiss = { showPageSetupDialog = false }
                    )
                }

                photoToCrop?.let { photo ->
                    val bmp = viewModel.loadPhotoBitmap(photo)
                    if (bmp != null) {
                        PhotoCropDialog(
                            bitmap = bmp,
                            onCropConfirmed = { l, t, r, b ->
                                viewModel.cropPhoto(photo.id, l, t, r, b)
                            },
                            onDismiss = { photoToCrop = null }
                        )
                    } else {
                        photoToCrop = null
                    }
                }

                pendingTextBoxRequest?.let { (x, y, existing) ->
                    TextBoxEditDialog(
                        initialX = x,
                        initialY = y,
                        existing = existing,
                        defaultColor = state.activeColorArgb,
                        onDismiss = { pendingTextBoxRequest = null },
                        onSave = viewModel::upsertTextBox,
                        onDelete = viewModel::deleteTextBox
                    )
                }

                selectedPhotoForActions?.let { photo ->
                    PhotoActionDialog(
                        photo = photo,
                        onDismiss = { selectedPhotoForActions = null },
                        onFocusPhotoForZoom950 = { activeCanvasView?.focusOnPhoto(photo) },
                        onScaleLarger = { viewModel.resizePhoto(photo.id, 1.25f) },
                        onScaleSmaller = { viewModel.resizePhoto(photo.id, 0.80f) },
                        onRotate90 = { viewModel.rotatePhoto90(photo.id) },
                        onDelete = { viewModel.deletePhoto(photo.id) }
                    )
                }

                state.pendingCapture?.let { cap ->
                    RegionCaptureResultDialog(
                        capture = cap,
                        onDismiss = viewModel::dismissPendingCapture,
                        onInsertCurrentPage = viewModel::insertPendingCaptureOnCurrentPage,
                        onInsertNewPage = viewModel::insertPendingCaptureOnNewPage,
                        onSaveToGallery = {
                            viewModel.savePendingCaptureToGallery()
                        },
                        onSaveToChosenFolder = {
                            saveCaptureFileLauncher.launch("InkNotes_Captura_${System.currentTimeMillis()}.jpg")
                        }
                    )
                }
            }
        }
    }
}

package com.inknotes.tablet.ui.editor

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.EditOff
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.inknotes.tablet.canvas.InkCanvasView
import com.inknotes.tablet.canvas.ZoomController
import com.inknotes.tablet.model.BrushPreset
import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.PhotoElement
import com.inknotes.tablet.model.ScribbleSensitivity
import com.inknotes.tablet.model.ShapeKind
import com.inknotes.tablet.model.TextBoxElement
import com.inknotes.tablet.ui.UiState
import com.inknotes.tablet.ui.theme.LocalInkPalette
import kotlin.math.roundToInt

@Composable
fun NotebookEditorScreen(
    state: UiState,
    photoProvider: (PhotoElement) -> Bitmap?,
    onBackToLibrary: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onShowThumbnails: () -> Unit,
    onShowAddPage: () -> Unit,
    onShowPageSetup: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onScrollToAdjacentPage: (Int) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleHandwriting: () -> Unit,
    onToggleStylusOnly: () -> Unit,
    onSelectTool: (PenTool) -> Unit,
    onSelectColor: (Long) -> Unit,
    onAddCustomColor: (Long) -> Unit,
    onRemoveCustomColor: (Long) -> Unit,
    onSelectStrokeWidth: (Float) -> Unit,
    onSelectOpacity: (Float) -> Unit,
    onSelectEraserWidth: (Float) -> Unit,
    onApplyPreset: (BrushPreset) -> Unit,
    onSaveFavoritePreset: () -> Unit,
    onSelectShapeKind: (ShapeKind) -> Unit,
    onStabilizationChange: (Float) -> Unit,
    onToggleHoldToShape: (Boolean) -> Unit,
    onToggleScribbleToErase: (Boolean) -> Unit,
    onSelectScribbleSensitivity: (ScribbleSensitivity) -> Unit,
    onToggleAutoStraightHighlighter: (Boolean) -> Unit,
    onToggleEraseHighlighterOnly: (Boolean) -> Unit,
    onToggleAutoDeselectEraser: (Boolean) -> Unit,
    onRestorePreviousTool: () -> Unit,
    onToggleFloatingToolbarHidden: () -> Unit,
    onToggleShapeFill: (Boolean) -> Unit,
    onUpdateToolbarOffset: (Float, Float) -> Unit,
    onResetToolbarPosition: () -> Unit,
    onMoveToolInToolbar: (PenTool, Int) -> Unit,
    onToggleToolVisibility: (PenTool) -> Unit,
    onUpdateToolbarAppearance: (Boolean, Boolean) -> Unit,
    onSelectActivePalette: (Int) -> Unit,
    onClearPageInk: () -> Unit,
    onToggleCaptureMode: (Boolean) -> Unit,
    onRequestTakePhoto: () -> Unit,
    onRequestPickPhoto: () -> Unit,
    onRequestCropPhoto: (PhotoElement) -> Unit,
    onRotatePhoto90: (String) -> Unit,
    onDeletePhoto: (String) -> Unit,
    onActivePhotoChanged: (PhotoElement?) -> Unit,
    onToggleAiPanel: () -> Unit,
    onRequestExportPdf: () -> Unit,
    onRequestSharePdf: () -> Unit,
    onRequestDriveSync: () -> Unit,
    onRequestNotionSync: () -> Unit,
    onToggleNotebookNotionAutoSync: () -> Unit,
    onOpenGoogleAccount: () -> Unit,
    onOpenStylePicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onPageMutated: (NotePage, Boolean) -> Unit,
    onZoomChanged: (Int, Boolean) -> Unit,
    onRequestTextBoxAt: (Float, Float, TextBoxElement?) -> Unit,
    onPhotoTapped: (PhotoElement) -> Unit,
    onRegionCaptured: (RectF) -> Unit,
    onViewportSettled: (RectF, Float) -> Unit,
    onSelectionChanged: (Int, Boolean) -> Unit,
    onSmartFeedback: (String) -> Unit,
    onRegisterCanvasRef: (InkCanvasView) -> Unit,
    aiSideSheetContent: @Composable () -> Unit
) {
    val activeTab = state.activeTab ?: return
    val activePage = state.activePage ?: return
    val prevPage = activeTab.pages.getOrNull(activeTab.currentPageIndex - 1)
    val nextPage = activeTab.pages.getOrNull(activeTab.currentPageIndex + 1)
    val activePhoto = state.activePhotoId?.let { id -> activePage.photos.firstOrNull { it.id == id } }
    val palette = LocalInkPalette.current
    val density = LocalDensity.current

    var canvasRef by remember { mutableStateOf<InkCanvasView?>(null) }
    var showZoomMenu by remember { mutableStateOf(false) }
    var showMediaMenu by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var cleanCanvasMode by remember { mutableStateOf(false) }

    // Studio popovers
    var showBrushStudio by remember { mutableStateOf(false) }
    var showColorCreator by remember { mutableStateOf(false) }
    var showEraserStudio by remember { mutableStateOf(false) }
    var showShapeStudio by remember { mutableStateOf(false) }
    var showSmartAssist by remember { mutableStateOf(false) }
    var showToolbarCustomize by remember { mutableStateOf(false) }
    var showLassoStudio by remember { mutableStateOf(false) }

    // Persistent movable toolbar drag offsets (in px derived from dp)
    var localOffsetXDp by remember { mutableFloatStateOf(state.settings.toolbarOffsetXDp) }
    var localOffsetYDp by remember { mutableFloatStateOf(state.settings.toolbarOffsetYDp) }
    LaunchedEffect(state.settings.toolbarOffsetXDp, state.settings.toolbarOffsetYDp) {
        localOffsetXDp = state.settings.toolbarOffsetXDp
        localOffsetYDp = state.settings.toolbarOffsetYDp
    }

    val customColors = state.settings.parsedCustomColors()
    val visibleTools = remember(state.settings.toolbarOrderCsv, state.settings.hiddenToolsCsv) {
        state.settings.orderedVisibleTools()
    }
    val allToolsOrdered = remember(state.settings.toolbarOrderCsv) {
        state.settings.orderedAllTools()
    }
    val isEraser = state.activeTool == PenTool.ERASER_STROKE || state.activeTool == PenTool.ERASER_AREA
    val isInfinite = activePage.isInfiniteBoard || activePage.paperSize.isInfinite

    Column(modifier = Modifier.fillMaxSize().background(palette.deskBackground)) {
        // 1. Open Document Tabs Strip (hidden in Clean Canvas distraction-free mode)
        if (!cleanCanvasMode) {
            Surface(color = palette.tabBarBg, tonalElevation = 0.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    state.openTabs.forEach { tab ->
                        val isSelected = tab.meta.id == activeTab.meta.id
                        Surface(
                            color = if (isSelected) palette.topChromeBg else Color.Transparent,
                            shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                            border = if (isSelected) BorderStroke(1.dp, palette.borderSubtle) else null,
                            modifier = Modifier
                                .height(32.dp)
                                .clickable { onSelectTab(tab.meta.id) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp)
                            ) {
                                Icon(
                                    if (tab.meta.hasSourcePdf) Icons.Rounded.PictureAsPdf else Icons.AutoMirrored.Rounded.MenuBook,
                                    contentDescription = null,
                                    tint = if (isSelected) palette.primaryAccent else palette.textSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    tab.meta.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 12.sp,
                                    color = if (isSelected) palette.textPrimary else palette.textSecondary,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.width(126.dp)
                                )
                                IconButton(
                                    onClick = { onCloseTab(tab.meta.id) },
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar pestaña", tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                    IconButton(onClick = onBackToLibrary, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Add, contentDescription = "Abrir otro documento", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // 2. Unified Top Action Bar
            Surface(color = palette.topChromeBg, shadowElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = onBackToLibrary) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver", tint = palette.textPrimary)
                    }
                    IconButton(onClick = onShowThumbnails) {
                        Icon(Icons.Rounded.GridView, contentDescription = "Miniaturas", tint = palette.textPrimary)
                    }
                    IconButton(onClick = onUndo, enabled = state.canUndo) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Deshacer")
                    }
                    IconButton(onClick = onRedo, enabled = state.canRedo) {
                        Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Rehacer")
                    }

                    VerticalDivider(modifier = Modifier.height(26.dp).padding(horizontal = 3.dp), color = palette.borderSubtle)

                    // Prominent Handwriting ON / OFF Toggle
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (state.isHandwritingEnabled) palette.primaryAccent else palette.tabBarBg,
                        modifier = Modifier.clickable(onClick = onToggleHandwriting)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                if (state.isHandwritingEnabled) Icons.Rounded.Draw else Icons.Rounded.EditOff,
                                contentDescription = null,
                                tint = if (state.isHandwritingEnabled) MaterialTheme.colorScheme.onPrimary else palette.textPrimary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                if (state.isHandwritingEnabled) "Escritura ON" else "Lectura",
                                color = if (state.isHandwritingEnabled) MaterialTheme.colorScheme.onPrimary else palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (state.isHandwritingEnabled) {
                        FilterChip(
                            selected = state.stylusOnlyMode,
                            onClick = onToggleStylusOnly,
                            label = { Text(if (state.stylusOnlyMode) "Solo Stylus" else "Dedo+Stylus", fontSize = 11.sp) },
                            leadingIcon = {
                                Icon(
                                    if (state.stylusOnlyMode) Icons.Rounded.PanTool else Icons.Rounded.TouchApp,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        )
                    }

                    // Paper Size / Infinite Whiteboard pill
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isInfinite) Color(0xFF4F46E5).copy(alpha = 0.16f) else palette.tabBarBg,
                        modifier = Modifier.clickable(onClick = onShowPageSetup)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                if (isInfinite) Icons.Rounded.AllInclusive else Icons.Rounded.AspectRatio,
                                contentDescription = "Tamaño de papel",
                                tint = if (isInfinite) Color(0xFF4F46E5) else palette.primaryAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (isInfinite) "Pizarra ∞" else activePage.paperSize.labelEs,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                        }
                    }

                    // Zoom Pill (50% - 950%)
                    Box {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.primaryAccent.copy(alpha = if (state.isPhotoFocused) 0.22f else 0.10f),
                            modifier = Modifier.clickable { showZoomMenu = true }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.ZoomIn, contentDescription = null, tint = palette.primaryAccent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    text = if (state.isPhotoFocused) "Foto ${state.zoomPercent}%" else "${state.zoomPercent}%",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = palette.primaryAccent
                                )
                            }
                        }
                        DropdownMenu(expanded = showZoomMenu, onDismissRequest = { showZoomMenu = false }) {
                            Column(modifier = Modifier.width(260.dp).padding(12.dp)) {
                                Text(
                                    if (state.isPhotoFocused) "Zoom sobre la foto (máx 950%)" else "Zoom de escritura (máx 950%)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text("${state.zoomPercent}% / ${ZoomController.MAX_WRITING_ZOOM_PERCENT}% máx", fontSize = 12.sp, color = palette.primaryAccent)
                                Slider(
                                    value = state.zoomPercent.toFloat(),
                                    onValueChange = { pct -> canvasRef?.setZoomPercent(pct.toInt()) },
                                    valueRange = 50f..ZoomController.MAX_WRITING_ZOOM_PERCENT.toFloat()
                                )
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    listOf(100, 200, 500, 950).forEach { preset ->
                                        TextButton(onClick = { canvasRef?.setZoomPercent(preset); showZoomMenu = false }) {
                                            Text("$preset%", fontWeight = if (preset == 950) FontWeight.Bold else FontWeight.Medium)
                                        }
                                    }
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                TextButton(onClick = { canvasRef?.resetZoomFitPage(); showZoomMenu = false }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Ajustar hoja completa (100%)")
                                }
                            }
                        }
                    }

                    // Photos & Region Capture
                    Box {
                        IconButton(onClick = { showMediaMenu = true }) {
                            Icon(
                                Icons.Rounded.CameraAlt,
                                contentDescription = "Foto o Captura",
                                tint = if (state.isCaptureMode) palette.primaryAccent else palette.textPrimary
                            )
                        }
                        DropdownMenu(expanded = showMediaMenu, onDismissRequest = { showMediaMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Tomar foto con cámara") },
                                leadingIcon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) },
                                onClick = { showMediaMenu = false; onRequestTakePhoto() }
                            )
                            DropdownMenuItem(
                                text = { Text("Insertar foto de galería") },
                                leadingIcon = { Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null) },
                                onClick = { showMediaMenu = false; onRequestPickPhoto() }
                            )
                            DropdownMenuItem(
                                text = { Text("Capturar recorte (guardar o pegar)") },
                                leadingIcon = { Icon(Icons.Rounded.Crop, contentDescription = null) },
                                onClick = { showMediaMenu = false; onToggleCaptureMode(true) }
                            )
                        }
                    }

                    // Smart Writing Assist button
                    IconButton(onClick = { showSmartAssist = true }) {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Ayuda de trazado", tint = palette.primaryAccent)
                    }

                    // Visual Style Switcher
                    IconButton(onClick = onOpenStylePicker) {
                        Icon(Icons.Rounded.Palette, contentDescription = "Estilo visual", tint = palette.textPrimary)
                    }

                    // AI Summary Button
                    Button(
                        onClick = onToggleAiPanel,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isAiPanelOpen) palette.secondaryAccent else palette.primaryAccent.copy(alpha = 0.14f),
                            contentColor = if (state.isAiPanelOpen) Color.White else palette.primaryAccent
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("IA", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    IconButton(onClick = onShowAddPage) {
                        Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = "Añadir página", tint = palette.textPrimary)
                    }

                    // Show / Hide Floating Studio Toolbar Boxes
                    IconButton(onClick = onToggleFloatingToolbarHidden) {
                        Icon(
                            if (state.isFloatingToolbarHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            contentDescription = if (state.isFloatingToolbarHidden) "Mostrar barra de herramientas" else "Ocultar barra de herramientas",
                            tint = if (state.isFloatingToolbarHidden) palette.primaryAccent else palette.textPrimary
                        )
                    }

                    // Distraction-free Clean Canvas Mode toggle (matches reference screenshot!)
                    IconButton(onClick = { cleanCanvasMode = true }) {
                        Icon(Icons.Rounded.Fullscreen, contentDescription = "Lienzo limpio", tint = palette.textPrimary)
                    }

                    // Export / Drive / Notion Menu
                    Box {
                        IconButton(onClick = { showExportMenu = true }) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = "Exportar y Nube", tint = palette.primaryAccent)
                        }
                        DropdownMenu(expanded = showExportMenu, onDismissRequest = { showExportMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Exportar apuntes como PDF") },
                                leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null) },
                                onClick = { showExportMenu = false; onRequestExportPdf() }
                            )
                            DropdownMenuItem(
                                text = { Text("Compartir PDF") },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = { showExportMenu = false; onRequestSharePdf() }
                            )
                            DropdownMenuItem(
                                text = { Text("Guardar en Google Drive") },
                                leadingIcon = { Icon(Icons.Rounded.CloudUpload, contentDescription = null) },
                                onClick = { showExportMenu = false; onRequestDriveSync() }
                            )
                            DropdownMenuItem(
                                text = { Text("Enviar a Notion ahora") },
                                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                                onClick = { showExportMenu = false; onRequestNotionSync() }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(if (activeTab.meta.notionAutoSync) "Auto-Notion: ACTIVADO" else "Auto-Notion: Desactivado")
                                },
                                onClick = { showExportMenu = false; onToggleNotebookNotionAutoSync() }
                            )
                            DropdownMenuItem(
                                text = { Text("Cuenta Google (IA y Drive)") },
                                onClick = { showExportMenu = false; onOpenGoogleAccount() }
                            )
                            DropdownMenuItem(
                                text = { Text("Ajustes avanzados") },
                                leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                onClick = { showExportMenu = false; onOpenSettings() }
                            )
                        }
                    }
                }
            }
        }

        // Capture Mode Banner
        if (state.isCaptureMode) {
            Surface(color = palette.primaryAccent, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Arrastra un rectángulo sobre la zona que deseas capturar (podrás guardarla en Galería o insertarla).",
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    TextButton(onClick = { onToggleCaptureMode(false) }) {
                        Text("Cancelar", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 3. Main Canvas + Natural Illustrated Floating Dock + Right Ruler Scrubber + AI Panel
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxHeight()) {
                val maxWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(320f)
                val maxHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(320f)

                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        InkCanvasView(ctx).apply {
                            listener = object : InkCanvasView.Listener {
                                override fun onPageMutated(updatedPage: NotePage, pushUndo: Boolean) {
                                    onPageMutated(updatedPage, pushUndo)
                                }
                                override fun onZoomPercentChanged(displayPercent: Int, isPhotoFocused: Boolean) {
                                    onZoomChanged(displayPercent, isPhotoFocused)
                                }
                                override fun onRequestTextBoxAt(pageX: Float, pageY: Float, existing: TextBoxElement?) {
                                    onRequestTextBoxAt(pageX, pageY, existing)
                                }
                                override fun onPhotoTapped(photo: PhotoElement) {
                                    onPhotoTapped(photo)
                                }
                                override fun onActivePhotoChanged(photo: PhotoElement?) {
                                    onActivePhotoChanged(photo)
                                }
                                override fun onScrollToAdjacentPage(delta: Int) {
                                    onScrollToAdjacentPage(delta)
                                }
                                override fun onRegionCaptured(worldRect: RectF) {
                                    onRegionCaptured(worldRect)
                                }
                                override fun onViewportSettled(visibleWorldRect: RectF, currentScale: Float) {
                                    onViewportSettled(visibleWorldRect, currentScale)
                                }
                                override fun onSelectionChanged(selectedCount: Int, hasLassoRegion: Boolean) {
                                    onSelectionChanged(selectedCount, hasLassoRegion)
                                }
                                override fun onEraserGestureFinished() {
                                    onRestorePreviousTool()
                                }
                                override fun onSmartActionFeedback(messageEs: String) {
                                    onSmartFeedback(messageEs)
                                }
                            }
                            canvasRef = this
                            onRegisterCanvasRef(this)
                        }
                    },
                    update = { view ->
                        view.setDeskBackgroundColor(palette.deskBackground.toArgb())
                        view.setPhotoBitmapProvider(photoProvider)
                        view.bindPage(
                            page = activePage,
                            syncGeneration = state.pageSyncGeneration,
                            resetView = false
                        )
                        view.setNeighborPages(
                            prev = prevPage,
                            next = nextPage,
                            pageIndex = activeTab.currentPageIndex,
                            pageCount = activeTab.pages.size
                        )
                        view.setPdfBitmaps(
                            baseBitmap = state.pdfBaseBitmap,
                            tileBitmap = state.pdfTileBitmap,
                            tileWorldRect = state.pdfTileWorldRect
                        )
                        view.updateToolConfig(
                            tool = state.activeTool,
                            colorArgb = state.activeColorArgb,
                            strokeWidth = state.activeStrokeWidth,
                            opacity = state.activeOpacity,
                            eraserWidth = state.activeEraserWidth,
                            shapeKind = state.activeShapeKind,
                            handwritingEnabled = state.isHandwritingEnabled,
                            stylusOnly = state.stylusOnlyMode,
                            captureMode = state.isCaptureMode,
                            stabilizationLevel = state.settings.stabilizationLevel,
                            holdToShapeEnabled = state.settings.holdToShapeEnabled,
                            scribbleToEraseEnabled = state.settings.scribbleToEraseEnabled,
                            autoStraightHighlighter = state.settings.autoStraightHighlighter,
                            eraseHighlighterOnly = state.settings.eraseHighlighterOnly,
                            shapeFillEnabled = state.settings.shapeFillEnabled,
                            scribbleSensitivity = state.settings.scribbleSensitivity,
                            autoDeselectEraser = state.settings.autoDeselectEraser
                        )
                    }
                )

                // Clean-Canvas exit button ("Hecho") when top bar is hidden
                if (cleanCanvasMode) {
                    Surface(
                        color = Color(0xFF2B2D33).copy(alpha = 0.90f),
                        shape = RoundedCornerShape(20.dp),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 12.dp, end = 24.dp)
                            .clickable { cleanCanvasMode = false }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.FullscreenExit, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Menú", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Natural Illustrated Draggable Dual-Capsule Toolbar (hideable so nothing covers the page!)
                if (state.isHandwritingEnabled && !state.isCaptureMode) {
                    if (!state.isFloatingToolbarHidden) {
                        val offXPx = with(density) { localOffsetXDp.dp.roundToPx() }
                        val offYPx = with(density) { localOffsetYDp.dp.roundToPx() }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(horizontal = 12.dp)
                        ) {
                            NaturalStudioFloatingDock(
                                visibleTools = visibleTools,
                                activeTool = state.activeTool,
                                activeShapeKind = state.activeShapeKind,
                                activeColorArgb = state.activeColorArgb,
                                activeStrokeWidth = state.activeStrokeWidth,
                                activeEraserWidth = state.activeEraserWidth,
                                eraseHighlighterOnly = state.settings.eraseHighlighterOnly,
                                customColors = customColors,
                                activePaletteIndex = state.settings.activePaletteIndex,
                                compact = state.settings.compactToolbar,
                                offsetXPx = offXPx,
                                offsetYPx = offYPx,
                                onDragDelta = { dx, dy ->
                                    val dxDp = with(density) { dx.toDp().value }
                                    val dyDp = with(density) { dy.toDp().value }
                                    val maxXDp = with(density) { (maxWidthPx * 0.42f).toDp().value }
                                    val maxYDp = with(density) { (maxHeightPx - 110f).coerceAtLeast(80f).toDp().value }
                                    localOffsetXDp = (localOffsetXDp + dxDp).coerceIn(-maxXDp, maxXDp)
                                    localOffsetYDp = (localOffsetYDp + dyDp).coerceIn(0f, maxYDp)
                                },
                                onDragEnd = { onUpdateToolbarOffset(localOffsetXDp, localOffsetYDp) },
                                onDoubleTapReset = {
                                    localOffsetXDp = 0f
                                    localOffsetYDp = 10f
                                    onResetToolbarPosition()
                                },
                                onSelectTool = { tool ->
                                    onSelectTool(tool)
                                    if (tool == PenTool.SHAPES) showShapeStudio = true
                                },
                                onOpenActiveToolStudio = {
                                    when {
                                        isEraser -> showEraserStudio = true
                                        state.activeTool == PenTool.SHAPES -> showShapeStudio = true
                                        state.activeTool == PenTool.LASSO -> showLassoStudio = true
                                        state.activeTool == PenTool.FOUNTAIN_PEN ||
                                            state.activeTool == PenTool.BALLPOINT_PEN ||
                                            state.activeTool == PenTool.CALLIGRAPHY_PEN ||
                                            state.activeTool == PenTool.BRUSH_PEN ||
                                            state.activeTool == PenTool.PENCIL ||
                                            state.activeTool == PenTool.HIGHLIGHTER -> showBrushStudio = true
                                        else -> showToolbarCustomize = true
                                    }
                                },
                                onOpenCustomize = { showToolbarCustomize = true },
                                onHideToolbar = onToggleFloatingToolbarHidden,
                                onSelectColor = onSelectColor,
                                onOpenColorWheel = { showColorCreator = true },
                                onSelectPalette = onSelectActivePalette
                            )
                        }
                    } else {
                        CollapsedToolbarRestorePill(
                            activeTool = state.activeTool,
                            activeColorArgb = state.activeColorArgb,
                            onShowToolbar = onToggleFloatingToolbarHidden,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 10.dp)
                        )
                    }
                }

                // Floating Exit Photo Focus pill when focused on a photo (up to 950%)
                if (state.isPhotoFocused) {
                    Surface(
                        color = palette.primaryAccent,
                        shape = RoundedCornerShape(20.dp),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 106.dp)
                            .clickable { canvasRef?.resetZoomFitPage() }
                    ) {
                        Text(
                            "Enfoque de foto: ${state.zoomPercent}% (máx 950%) · Toca para volver",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }

                // Floating Active Photo Quick Action Bar (move, resize via handles, crop, rotate, zoom 950%)
                if (activePhoto != null && !state.isCaptureMode) {
                    Surface(
                        color = Color(0xFF23252A).copy(alpha = 0.94f),
                        shape = RoundedCornerShape(20.dp),
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.dp, Color(0xFF3A3D45)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 60.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            TextButton(onClick = { canvasRef?.focusOnPhoto(activePhoto) }) {
                                Icon(Icons.Rounded.ZoomIn, contentDescription = null, tint = Color(0xFF93C5FD), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("950%", color = Color.White, fontSize = 12.sp)
                            }
                            TextButton(onClick = { onRequestCropPhoto(activePhoto) }) {
                                Icon(Icons.Rounded.Crop, contentDescription = null, tint = Color(0xFFA7F3D0), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Recortar", color = Color.White, fontSize = 12.sp)
                            }
                            IconButton(onClick = { onRotatePhoto90(activePhoto.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Girar 90°", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onDeletePhoto(activePhoto.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Eliminar foto", tint = Color(0xFFFCA5A5), modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { canvasRef?.clearActivePhoto() }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Listo", tint = Color(0xFFCBD5E1), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Floating Lasso Selection Action Pill (Capture circled region or delete selected elements)
                if ((state.hasLassoRegion || state.selectedElementCount > 0) && !state.isCaptureMode) {
                    val bottomPad = if (state.settings.showBottomMiniPill && !state.isFloatingToolbarHidden) 60.dp else 16.dp
                    Surface(
                        color = Color(0xFF23252A).copy(alpha = 0.94f),
                        shape = RoundedCornerShape(22.dp),
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.dp, Color(0xFF3A3D45)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = bottomPad)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            TextButton(onClick = { canvasRef?.captureActiveLassoRegion() }) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = Color(0xFF7DD3FC), modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Tomar captura", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (state.selectedElementCount > 0) {
                                TextButton(onClick = { canvasRef?.deleteSelectedElements() }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = null, tint = Color(0xFFFCA5A5), modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Eliminar (${state.selectedElementCount})", color = Color(0xFFFECACA), fontSize = 12.sp)
                                }
                            }
                            IconButton(onClick = { canvasRef?.clearSelection() }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cancelar selección", tint = Color(0xFFCBD5E1), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Bottom-center quick action pill (hidden automatically when floating toolbar boxes are hidden!)
                if (state.settings.showBottomMiniPill && !state.isFloatingToolbarHidden && !state.isCaptureMode) {
                    BottomQuickActionPill(
                        isEraserActive = isEraser,
                        canUndo = state.canUndo,
                        canRedo = state.canRedo,
                        onToggleEraser = {
                            if (isEraser) onRestorePreviousTool() else onSelectTool(PenTool.ERASER_STROKE)
                        },
                        onUndo = onUndo,
                        onRedo = onRedo,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                    )
                }

                // Subtle corner page counter (still tappable for thumbnails; scrolling up/down changes pages!)
                if (!cleanCanvasMode && !isInfinite) {
                    Surface(
                        color = palette.floatingIslandBg.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 26.dp, bottom = 14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            IconButton(onClick = onPrevPage, enabled = activeTab.currentPageIndex > 0, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Anterior", modifier = Modifier.size(16.dp))
                            }
                            Text(
                                "${activeTab.currentPageIndex + 1}/${activeTab.pages.size}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                                modifier = Modifier
                                    .clickable(onClick = onShowThumbnails)
                                    .padding(horizontal = 4.dp)
                            )
                            IconButton(onClick = onNextPage, enabled = activeTab.currentPageIndex < activeTab.pages.lastIndex, modifier = Modifier.size(26.dp)) {
                                Icon(Icons.Rounded.ChevronRight, contentDescription = "Siguiente", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Delicate right-edge vertical tick-ruler scrubber (matches reference screenshot!)
                if (!isInfinite && activeTab.pages.size > 1) {
                    RightEdgePageRulerScrubber(
                        currentPageIndex = activeTab.currentPageIndex,
                        totalPages = activeTab.pages.size,
                        onJumpToPage = onJumpToPage,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 2.dp)
                    )
                }
            }

            // Right-side Gemini AI panel when toggled open
            AnimatedVisibility(visible = state.isAiPanelOpen) {
                Surface(
                    modifier = Modifier.width(360.dp).fillMaxHeight(),
                    color = palette.cardBg,
                    shadowElevation = 6.dp
                ) {
                    aiSideSheetContent()
                }
            }
        }
    }

    // Studio Dialogs
    if (showBrushStudio) {
        BrushStudioDialog(
            tool = state.activeTool,
            colorArgb = state.activeColorArgb,
            width = state.activeStrokeWidth,
            opacity = state.activeOpacity,
            onWidthChange = onSelectStrokeWidth,
            onOpacityChange = onSelectOpacity,
            onSaveFavoritePreset = onSaveFavoritePreset,
            onDismiss = { showBrushStudio = false }
        )
    }

    if (showColorCreator) {
        CustomColorCreatorDialog(
            initialColorArgb = state.activeColorArgb,
            opacity = state.activeOpacity,
            customColors = customColors,
            onOpacityChange = onSelectOpacity,
            onSelectAndAddColor = onAddCustomColor,
            onRemoveCustomColor = onRemoveCustomColor,
            onDismiss = { showColorCreator = false }
        )
    }

    if (showEraserStudio) {
        EraserStudioDialog(
            eraseWholeStroke = state.activeTool == PenTool.ERASER_STROKE,
            eraserWidth = state.activeEraserWidth,
            eraseHighlighterOnly = state.settings.eraseHighlighterOnly,
            autoDeselectEraser = state.settings.autoDeselectEraser,
            onSelectMode = { whole ->
                onSelectTool(if (whole) PenTool.ERASER_STROKE else PenTool.ERASER_AREA)
            },
            onWidthChange = onSelectEraserWidth,
            onToggleHighlighterOnly = onToggleEraseHighlighterOnly,
            onToggleAutoDeselect = onToggleAutoDeselectEraser,
            onClearPageInk = onClearPageInk,
            onDismiss = { showEraserStudio = false }
        )
    }

    if (showLassoStudio) {
        LassoStudioDialog(
            hasLassoRegion = state.hasLassoRegion,
            selectedCount = state.selectedElementCount,
            onCaptureSelection = { canvasRef?.captureActiveLassoRegion() },
            onStartRectangleCapture = { onToggleCaptureMode(true) },
            onClearSelection = { canvasRef?.clearSelection() },
            onDismiss = { showLassoStudio = false }
        )
    }

    if (showShapeStudio) {
        ShapeStudioDialog(
            activeShapeKind = state.activeShapeKind,
            activeColorArgb = state.activeColorArgb,
            shapeFillEnabled = state.settings.shapeFillEnabled,
            onToggleShapeFill = onToggleShapeFill,
            onSelectShape = onSelectShapeKind,
            onDismiss = { showShapeStudio = false }
        )
    }

    if (showSmartAssist) {
        SmartWritingAssistDialog(
            stabilizationLevel = state.settings.stabilizationLevel,
            holdToShapeEnabled = state.settings.holdToShapeEnabled,
            scribbleToEraseEnabled = state.settings.scribbleToEraseEnabled,
            scribbleSensitivity = state.settings.scribbleSensitivity,
            autoStraightHighlighter = state.settings.autoStraightHighlighter,
            shapeFillEnabled = state.settings.shapeFillEnabled,
            onStabilizationChange = onStabilizationChange,
            onToggleHoldToShape = onToggleHoldToShape,
            onToggleScribbleToErase = onToggleScribbleToErase,
            onSelectScribbleSensitivity = onSelectScribbleSensitivity,
            onToggleAutoStraightHighlighter = onToggleAutoStraightHighlighter,
            onToggleShapeFill = onToggleShapeFill,
            onDismiss = { showSmartAssist = false }
        )
    }

    if (showToolbarCustomize) {
        ToolbarCustomizeDialog(
            allToolsOrdered = allToolsOrdered,
            hiddenChecker = { state.settings.isToolHidden(it) },
            compactToolbar = state.settings.compactToolbar,
            showBottomMiniPill = state.settings.showBottomMiniPill,
            onMoveTool = onMoveToolInToolbar,
            onToggleToolVisible = onToggleToolVisibility,
            onToggleCompact = { c -> onUpdateToolbarAppearance(c, state.settings.showBottomMiniPill) },
            onToggleBottomMiniPill = { p -> onUpdateToolbarAppearance(state.settings.compactToolbar, p) },
            onResetPosition = {
                localOffsetXDp = 0f
                localOffsetYDp = 10f
                onResetToolbarPosition()
            },
            onMoveToBottom = {
                localOffsetXDp = 0f
                localOffsetYDp = 420f
                onUpdateToolbarOffset(0f, 420f)
            },
            onHideToolbarNow = onToggleFloatingToolbarHidden,
            onDismiss = { showToolbarCustomize = false }
        )
    }
}

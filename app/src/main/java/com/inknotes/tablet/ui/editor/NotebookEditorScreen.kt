package com.inknotes.tablet.ui.editor

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditOff
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.LineWeight
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TouchApp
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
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

private val DEFAULT_QUICK_COLORS = listOf(
    0xFF111827L, // Negro tinta
    0xFF1B4FD8L, // Azul zafiro
    0xFFDC2626L, // Rojo
    0xFF059669L, // Verde esmeralda
    0xFF7C3AEDL, // Morado
    0xFFFDE047L, // Amarillo subrayador
    0xFF67E8F9L, // Cian pastel
    0xFFF9A8D4L  // Rosa pastel
)

private fun toolIcon(tool: PenTool): ImageVector = when (tool) {
    PenTool.FOUNTAIN_PEN -> Icons.Rounded.Create
    PenTool.BALLPOINT_PEN -> Icons.Rounded.Gesture
    PenTool.CALLIGRAPHY_PEN -> Icons.Rounded.HistoryEdu
    PenTool.BRUSH_PEN -> Icons.Rounded.Brush
    PenTool.PENCIL -> Icons.Rounded.Edit
    PenTool.HIGHLIGHTER -> Icons.Rounded.Highlight
    PenTool.ERASER_STROKE, PenTool.ERASER_AREA -> Icons.Rounded.AutoFixOff
    PenTool.SHAPES -> Icons.Rounded.Category
    PenTool.LASSO -> Icons.Rounded.SelectAll
    PenTool.TEXT_BOX -> Icons.Rounded.TextFields
    PenTool.LASER_POINTER -> Icons.Rounded.RadioButtonChecked
}

@Composable
fun NotebookEditorScreen(
    state: UiState,
    photoProvider: (PhotoElement) -> Bitmap?,
    onBackToLibrary: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onShowThumbnails: () -> Unit,
    onShowAddPage: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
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
    onToggleShapeFill: (Boolean) -> Unit,
    onClearPageInk: () -> Unit,
    onToggleCaptureMode: (Boolean) -> Unit,
    onRequestTakePhoto: () -> Unit,
    onRequestPickPhoto: () -> Unit,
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
    onSelectionChanged: (Int) -> Unit,
    onSmartFeedback: (String) -> Unit,
    onRegisterCanvasRef: (InkCanvasView) -> Unit,
    aiSideSheetContent: @Composable () -> Unit
) {
    val activeTab = state.activeTab ?: return
    val activePage = state.activePage ?: return
    val palette = LocalInkPalette.current

    var canvasRef by remember { mutableStateOf<InkCanvasView?>(null) }
    var showZoomMenu by remember { mutableStateOf(false) }
    var showMediaMenu by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var showShapeMenu by remember { mutableStateOf(false) }

    // Samsung Notes + GoodNotes Studio popovers
    var showBrushStudio by remember { mutableStateOf(false) }
    var showColorCreator by remember { mutableStateOf(false) }
    var showEraserStudio by remember { mutableStateOf(false) }
    var showSmartAssist by remember { mutableStateOf(false) }

    val customColors = state.settings.parsedCustomColors()
    val allSwatches = remember(customColors) { (customColors + DEFAULT_QUICK_COLORS).distinct().take(14) }
    val presets = state.settings.parsedBrushPresets()

    Column(modifier = Modifier.fillMaxSize().background(palette.deskBackground)) {
        // 1. Open Document Tabs Strip (cohesive theme palette)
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
                                modifier = Modifier.width(130.dp)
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
                    .height(54.dp)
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

                VerticalDivider(modifier = Modifier.height(26.dp).padding(horizontal = 4.dp), color = palette.borderSubtle)

                // Prominent Handwriting ON / OFF Toggle
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (state.isHandwritingEnabled) palette.primaryAccent else palette.tabBarBg,
                    modifier = Modifier.clickable(onClick = onToggleHandwriting)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            if (state.isHandwritingEnabled) Icons.Rounded.Draw else Icons.Rounded.EditOff,
                            contentDescription = null,
                            tint = if (state.isHandwritingEnabled) MaterialTheme.colorScheme.onPrimary else palette.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (state.isHandwritingEnabled) "Escritura ON" else "Lectura (OFF)",
                            color = if (state.isHandwritingEnabled) MaterialTheme.colorScheme.onPrimary else palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (state.isHandwritingEnabled) {
                    FilterChip(
                        selected = state.stylusOnlyMode,
                        onClick = onToggleStylusOnly,
                        label = { Text(if (state.stylusOnlyMode) "Solo Stylus" else "Dedo+Stylus", fontSize = 12.sp) },
                        leadingIcon = {
                            Icon(
                                if (state.stylusOnlyMode) Icons.Rounded.PanTool else Icons.Rounded.TouchApp,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }

                VerticalDivider(modifier = Modifier.height(26.dp).padding(horizontal = 4.dp), color = palette.borderSubtle)

                // Zoom Pill (50% - 950%, supports Photo-Relative Focus!)
                Box {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.primaryAccent.copy(alpha = if (state.isPhotoFocused) 0.22f else 0.10f),
                        modifier = Modifier.clickable { showZoomMenu = true }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Icon(Icons.Rounded.ZoomIn, contentDescription = null, tint = palette.primaryAccent, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (state.isPhotoFocused) "Foto ${state.zoomPercent}%" else "${state.zoomPercent}%",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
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
                                Text("Ajustar página completa (100%)")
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
                            text = { Text("Capturar recorte del apunte") },
                            leadingIcon = { Icon(Icons.Rounded.Crop, contentDescription = null) },
                            onClick = { showMediaMenu = false; onToggleCaptureMode(true) }
                        )
                    }
                }

                // Theme / Visual Style Switcher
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
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Resumen IA", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }

                IconButton(onClick = onShowAddPage) {
                    Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = "Añadir página", tint = palette.textPrimary)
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
                                Text(
                                    if (activeTab.meta.notionAutoSync) "Auto-Notion: ACTIVADO"
                                    else "Auto-Notion: Desactivado"
                                )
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

        // Capture Mode Banner
        if (state.isCaptureMode) {
            Surface(color = palette.primaryAccent, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Arrastra un rectángulo sobre la zona que quieres capturar o recortar.",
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

        // 3. Main Canvas + Floating Samsung Notes / GoodNotes Hybrid Writing Island + AI Panel
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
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

                                override fun onRegionCaptured(worldRect: RectF) {
                                    onRegionCaptured(worldRect)
                                }

                                override fun onViewportSettled(visibleWorldRect: RectF, currentScale: Float) {
                                    onViewportSettled(visibleWorldRect, currentScale)
                                }

                                override fun onSelectionChanged(selectedCount: Int) {
                                    onSelectionChanged(selectedCount)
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
                            scribbleSensitivity = state.settings.scribbleSensitivity
                        )
                    }
                )

                // Floating Pill Writing Island (Samsung Notes + GoodNotes Studio Dock!)
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.isHandwritingEnabled && !state.isCaptureMode,
                    enter = expandVertically(),
                    exit = shrinkVertically(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp, start = 12.dp, end = 12.dp)
                ) {
                    Surface(
                        color = palette.floatingIslandBg.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(24.dp),
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.dp, palette.borderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            val drawTools = listOf(
                                PenTool.FOUNTAIN_PEN to "Pluma",
                                PenTool.BALLPOINT_PEN to "Boli",
                                PenTool.CALLIGRAPHY_PEN to "Calig.",
                                PenTool.BRUSH_PEN to "Pincel",
                                PenTool.PENCIL to "Lápiz",
                                PenTool.HIGHLIGHTER to "Resaltar"
                            )
                            drawTools.forEach { (tool, shortLabel) ->
                                val selected = state.activeTool == tool
                                ToolPill(
                                    icon = toolIcon(tool),
                                    label = shortLabel,
                                    selected = selected,
                                    accent = palette.primaryAccent,
                                    colorDot = if (selected) Color(state.activeColorArgb) else null
                                ) {
                                    if (selected) showBrushStudio = true else onSelectTool(tool)
                                }
                            }

                            // Eraser (re-tap opens Eraser Studio!)
                            val isEraser = state.activeTool == PenTool.ERASER_STROKE || state.activeTool == PenTool.ERASER_AREA
                            ToolPill(
                                icon = Icons.Rounded.AutoFixOff,
                                label = "Borrar",
                                selected = isEraser,
                                accent = palette.primaryAccent,
                                colorDot = if (isEraser && state.settings.eraseHighlighterOnly) Color(0xFFF59E0B) else null
                            ) {
                                if (isEraser) showEraserStudio = true else onSelectTool(PenTool.ERASER_STROKE)
                            }

                            Box {
                                ToolPill(Icons.Rounded.Category, "Formas", state.activeTool == PenTool.SHAPES, palette.primaryAccent) {
                                    showShapeMenu = true
                                }
                                DropdownMenu(expanded = showShapeMenu, onDismissRequest = { showShapeMenu = false }) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (state.settings.shapeFillEnabled) "Relleno suave: ACTIVADO"
                                                else "Relleno suave: Desactivado",
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (state.settings.shapeFillEnabled) palette.primaryAccent else palette.textPrimary
                                            )
                                        },
                                        onClick = { onToggleShapeFill(!state.settings.shapeFillEnabled) }
                                    )
                                    HorizontalDivider()
                                    ShapeKind.entries.forEach { kind ->
                                        DropdownMenuItem(
                                            text = { Text(kind.label) },
                                            onClick = { showShapeMenu = false; onSelectShapeKind(kind) }
                                        )
                                    }
                                }
                            }

                            ToolPill(Icons.Rounded.SelectAll, "Lazo", state.activeTool == PenTool.LASSO, palette.primaryAccent) {
                                onSelectTool(PenTool.LASSO)
                            }
                            ToolPill(Icons.Rounded.TextFields, "Texto", state.activeTool == PenTool.TEXT_BOX, palette.primaryAccent) {
                                onSelectTool(PenTool.TEXT_BOX)
                            }
                            ToolPill(Icons.Rounded.RadioButtonChecked, "Láser", state.activeTool == PenTool.LASER_POINTER, palette.primaryAccent) {
                                onSelectTool(PenTool.LASER_POINTER)
                            }

                            VerticalDivider(modifier = Modifier.height(26.dp).padding(horizontal = 3.dp), color = palette.borderSubtle)

                            // Brush Size + Opacity studio button
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = palette.tabBarBg,
                                modifier = Modifier.clickable {
                                    if (isEraser) showEraserStudio = true else showBrushStudio = true
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Rounded.LineWeight, contentDescription = "Grosor y opacidad", tint = palette.primaryAccent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    val widthLabel = if (state.activeStrokeWidth < 10f) {
                                        String.format(java.util.Locale.US, "%.1fpt", state.activeStrokeWidth)
                                    } else {
                                        "${state.activeStrokeWidth.roundToInt()}pt"
                                    }
                                    Text(
                                        if (isEraser) "${state.activeEraserWidth.roundToInt()}pt"
                                        else "$widthLabel · ${(state.activeOpacity * 100).roundToInt()}%",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.textPrimary
                                    )
                                }
                            }

                            // Favorite Brush Presets (Samsung Notes quick-switch!)
                            presets.take(3).forEach { preset ->
                                val isDarkPreset = isDarkColorArgb(preset.colorArgb)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isDarkPreset) palette.textSecondary.copy(alpha = 0.22f)
                                            else Color(preset.colorArgb).copy(alpha = 0.16f)
                                        )
                                        .border(
                                            1.dp,
                                            if (isDarkPreset) palette.textSecondary.copy(alpha = 0.55f)
                                            else Color(preset.colorArgb).copy(alpha = 0.7f),
                                            CircleShape
                                        )
                                        .clickable { onApplyPreset(preset) }
                                ) {
                                    Icon(
                                        toolIcon(preset.tool),
                                        contentDescription = "Favorito ${preset.tool.label}",
                                        tint = Color(preset.colorArgb),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

                            VerticalDivider(modifier = Modifier.height(26.dp).padding(horizontal = 3.dp), color = palette.borderSubtle)

                            // Color Swatches + '+' Custom Color Creator
                            allSwatches.take(8).forEach { argb ->
                                val selected = state.activeColorArgb == argb
                                val borderColor = when {
                                    selected -> palette.primaryAccent
                                    isDarkColorArgb(argb) -> palette.textSecondary.copy(alpha = 0.55f)
                                    else -> Color.Black.copy(alpha = 0.2f)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(if (selected) 26.dp else 22.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = borderColor,
                                            shape = CircleShape
                                        )
                                        .clickable { onSelectColor(argb) }
                                )
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(palette.tabBarBg)
                                    .border(1.dp, palette.borderSubtle, CircleShape)
                                    .clickable { showColorCreator = true }
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Más colores", tint = palette.primaryAccent, modifier = Modifier.size(16.dp))
                            }

                            VerticalDivider(modifier = Modifier.height(26.dp).padding(horizontal = 3.dp), color = palette.borderSubtle)

                            // Smart Writing Assistance Button (Stabilizer, Hold-to-Shape, Scribble-to-Erase)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = palette.primaryAccent.copy(alpha = 0.14f),
                                modifier = Modifier.clickable { showSmartAssist = true }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Ayuda", tint = palette.primaryAccent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Ayuda", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.primaryAccent)
                                }
                            }

                            if (state.selectedElementCount > 0) {
                                OutlinedButton(
                                    onClick = { canvasRef?.deleteSelectedElements() },
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("(${state.selectedElementCount})", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                // Floating Exit Photo Focus pill when focused on a photo (up to 950%)
                if (state.isPhotoFocused) {
                    Surface(
                        color = palette.primaryAccent,
                        shape = RoundedCornerShape(20.dp),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 68.dp)
                            .clickable { canvasRef?.resetZoomFitPage() }
                    ) {
                        Text(
                            "Enfoque de foto: ${state.zoomPercent}% (máx 950% del tamaño total) · Toca para volver",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }

                // Subtle bottom-center Page Navigation pill
                Surface(
                    color = palette.floatingIslandBg.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(24.dp),
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        IconButton(
                            onClick = onPrevPage,
                            enabled = activeTab.currentPageIndex > 0,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Anterior")
                        }
                        Text(
                            "Página ${activeTab.currentPageIndex + 1} / ${activeTab.pages.size}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary,
                            modifier = Modifier
                                .clickable(onClick = onShowThumbnails)
                                .padding(horizontal = 10.dp)
                        )
                        IconButton(
                            onClick = onNextPage,
                            enabled = activeTab.currentPageIndex < activeTab.pages.lastIndex,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Siguiente")
                        }
                    }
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

    // Writing Studio Dialogs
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
            customColors = customColors,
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
            onSelectMode = { whole ->
                onSelectTool(if (whole) PenTool.ERASER_STROKE else PenTool.ERASER_AREA)
            },
            onWidthChange = onSelectEraserWidth,
            onToggleHighlighterOnly = onToggleEraseHighlighterOnly,
            onClearPageInk = onClearPageInk,
            onDismiss = { showEraserStudio = false }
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
}

private fun isDarkColorArgb(argb: Long): Boolean {
    val r = ((argb shr 16) and 0xFF) / 255.0
    val g = ((argb shr 8) and 0xFF) / 255.0
    val b = (argb and 0xFF) / 255.0
    return (0.299 * r + 0.587 * g + 0.114 * b) < 0.22
}

@Composable
private fun ToolPill(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accent: Color,
    colorDot: Color? = null,
    onClick: () -> Unit
) {
    val palette = LocalInkPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else Color.Transparent,
        border = if (selected) BorderStroke(1.5.dp, accent) else null,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (selected) accent else palette.textSecondary,
                modifier = Modifier.size(17.dp)
            )
            if (colorDot != null) {
                Spacer(Modifier.width(3.dp))
                Box(Modifier.size(7.dp).clip(CircleShape).background(colorDot))
            }
            Spacer(Modifier.width(3.dp))
            Text(
                label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) accent else palette.textSecondary
            )
        }
    }
}

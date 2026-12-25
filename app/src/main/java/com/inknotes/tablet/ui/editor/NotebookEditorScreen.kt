package com.inknotes.tablet.ui.editor

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.EditOff
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.Category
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.inknotes.tablet.canvas.InkCanvasView
import com.inknotes.tablet.canvas.ZoomController
import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.PhotoElement
import com.inknotes.tablet.model.ShapeKind
import com.inknotes.tablet.model.TextBoxElement
import com.inknotes.tablet.ui.UiState
import com.inknotes.tablet.ui.theme.InkPrimary
import com.inknotes.tablet.ui.theme.InkToolbarSurface

private val INK_COLOR_SWATCHES = listOf(
    0xFF111827L, // Negro
    0xFF1B4FD8L, // Azul tinta
    0xFFDC2626L, // Rojo
    0xFF059669L, // Verde
    0xFF7C3AEDL, // Morado
    0xFFFDE047L, // Amarillo subrayador
    0xFF67E8F9L, // Cian subrayador
    0xFFF9A8D4L  // Rosa subrayador
)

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
    onSelectStrokeWidth: (Float) -> Unit,
    onSelectShapeKind: (ShapeKind) -> Unit,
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
    onOpenSettings: () -> Unit,
    onPageMutated: (NotePage, Boolean) -> Unit,
    onZoomChanged: (Int, Boolean) -> Unit,
    onRequestTextBoxAt: (Float, Float, TextBoxElement?) -> Unit,
    onPhotoTapped: (PhotoElement) -> Unit,
    onRegionCaptured: (RectF) -> Unit,
    onViewportSettled: (RectF, Float) -> Unit,
    onSelectionChanged: (Int) -> Unit,
    onRegisterCanvasRef: (InkCanvasView) -> Unit,
    aiSideSheetContent: @Composable () -> Unit
) {
    val activeTab = state.activeTab ?: return
    val activePage = state.activePage ?: return

    var canvasRef by remember { mutableStateOf<InkCanvasView?>(null) }
    var showZoomMenu by remember { mutableStateOf(false) }
    var showMediaMenu by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var showShapeMenu by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFE5E9F2))) {
        // 1. GoodNotes Open Document Tabs Strip
        Surface(color = Color(0xFFE2E8F0), tonalElevation = 0.dp) {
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
                        color = if (isSelected) InkToolbarSurface else Color(0xFFCBD5E1).copy(alpha = 0.65f),
                        shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp),
                        modifier = Modifier
                            .height(32.dp)
                            .clickable { onSelectTab(tab.meta.id) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp)
                        ) {
                            Icon(
                                if (tab.meta.hasSourcePdf) Icons.Rounded.PictureAsPdf else Icons.Rounded.MenuBook,
                                contentDescription = null,
                                tint = if (isSelected) InkPrimary else Color(0xFF475569),
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                tab.meta.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.width(130.dp)
                            )
                            IconButton(
                                onClick = { onCloseTab(tab.meta.id) },
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cerrar pestaña", modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
                IconButton(onClick = onBackToLibrary, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = "Abrir otro documento", modifier = Modifier.size(18.dp))
                }
            }
        }

        // 2. Primary GoodNotes Top Bar
        Surface(color = InkToolbarSurface, shadowElevation = 2.dp) {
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
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver a Biblioteca")
                }
                IconButton(onClick = onShowThumbnails) {
                    Icon(Icons.Rounded.GridView, contentDescription = "Miniaturas de páginas")
                }
                IconButton(onClick = onUndo, enabled = state.canUndo) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Deshacer")
                }
                IconButton(onClick = onRedo, enabled = state.canRedo) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Rehacer")
                }

                VerticalDivider(modifier = Modifier.height(28.dp).padding(horizontal = 4.dp))

                // Prominent Handwriting ON / OFF Toggle Pill
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (state.isHandwritingEnabled) InkPrimary else Color(0xFFE2E8F0),
                    modifier = Modifier.clickable(onClick = onToggleHandwriting)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            if (state.isHandwritingEnabled) Icons.Rounded.Draw else Icons.Rounded.EditOff,
                            contentDescription = null,
                            tint = if (state.isHandwritingEnabled) Color.White else Color(0xFF334155),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (state.isHandwritingEnabled) "Escritura ON" else "Lectura (OFF)",
                            color = if (state.isHandwritingEnabled) Color.White else Color(0xFF334155),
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

                VerticalDivider(modifier = Modifier.height(28.dp).padding(horizontal = 4.dp))

                // Zoom Badge (50% - 950%, supports Photo-Relative Focus!)
                Box {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (state.isPhotoFocused) Color(0xFFDBEAFE) else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable { showZoomMenu = true }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Icon(Icons.Rounded.ZoomIn, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (state.isPhotoFocused) "Foto ${state.zoomPercent}%" else "${state.zoomPercent}%",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = InkPrimary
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
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${state.zoomPercent}% / ${ZoomController.MAX_WRITING_ZOOM_PERCENT}% máx",
                                fontSize = 12.sp,
                                color = InkPrimary
                            )
                            Slider(
                                value = state.zoomPercent.toFloat(),
                                onValueChange = { pct -> canvasRef?.setZoomPercent(pct.toInt()) },
                                valueRange = 50f..ZoomController.MAX_WRITING_ZOOM_PERCENT.toFloat()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                listOf(100, 200, 500, 950).forEach { preset ->
                                    TextButton(onClick = {
                                        canvasRef?.setZoomPercent(preset)
                                        showZoomMenu = false
                                    }) {
                                        Text(if (preset == 950) "950%" else "$preset%", fontWeight = if (preset == 950) FontWeight.Bold else FontWeight.Medium)
                                    }
                                }
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            TextButton(
                                onClick = {
                                    canvasRef?.resetZoomFitPage()
                                    showZoomMenu = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Ajustar página completa (100%)")
                            }
                        }
                    }
                }

                // Photos & Region Capture Menu
                Box {
                    IconButton(onClick = { showMediaMenu = true }) {
                        Icon(
                            Icons.Rounded.CameraAlt,
                            contentDescription = "Foto o Captura",
                            tint = if (state.isCaptureMode) InkPrimary else MaterialTheme.colorScheme.onSurface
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

                // AI PDF Summarizer Button (Gemini)
                Button(
                    onClick = onToggleAiPanel,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isAiPanelOpen) Color(0xFF4F46E5) else Color(0xFFEEF2FF),
                        contentColor = if (state.isAiPanelOpen) Color.White else Color(0xFF4338CA)
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Resumen IA", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }

                IconButton(onClick = onShowAddPage) {
                    Icon(Icons.Rounded.NoteAdd, contentDescription = "Añadir página")
                }

                // Export / Google Drive Menu
                Box {
                    IconButton(onClick = { showExportMenu = true }) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = "Exportar y Drive", tint = InkPrimary)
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

        // 3. Secondary GoodNotes Pen Tool Strip (hidden when handwriting is OFF!)
        AnimatedVisibility(
            visible = state.isHandwritingEnabled && !state.isCaptureMode,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Surface(color = Color(0xFFF1F5F9), shadowElevation = 1.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ToolChip(Icons.Rounded.Create, "Pluma", state.activeTool == PenTool.FOUNTAIN_PEN) {
                        onSelectTool(PenTool.FOUNTAIN_PEN)
                    }
                    ToolChip(Icons.Rounded.Gesture, "Boli", state.activeTool == PenTool.BALLPOINT_PEN) {
                        onSelectTool(PenTool.BALLPOINT_PEN)
                    }
                    ToolChip(Icons.Rounded.Brush, "Pincel", state.activeTool == PenTool.BRUSH_PEN) {
                        onSelectTool(PenTool.BRUSH_PEN)
                    }
                    ToolChip(Icons.Rounded.Highlight, "Subrayar", state.activeTool == PenTool.HIGHLIGHTER) {
                        onSelectTool(PenTool.HIGHLIGHTER)
                    }
                    ToolChip(Icons.Rounded.AutoFixOff, "Borrar", state.activeTool == PenTool.ERASER_STROKE) {
                        onSelectTool(PenTool.ERASER_STROKE)
                    }
                    ToolChip(Icons.Rounded.SelectAll, "Lazo", state.activeTool == PenTool.LASSO) {
                        onSelectTool(PenTool.LASSO)
                    }
                    Box {
                        ToolChip(Icons.Rounded.Category, "Formas", state.activeTool == PenTool.SHAPES) {
                            showShapeMenu = true
                        }
                        DropdownMenu(expanded = showShapeMenu, onDismissRequest = { showShapeMenu = false }) {
                            ShapeKind.entries.forEach { kind ->
                                DropdownMenuItem(
                                    text = { Text(kind.label) },
                                    onClick = { showShapeMenu = false; onSelectShapeKind(kind) }
                                )
                            }
                        }
                    }
                    ToolChip(Icons.Rounded.TextFields, "Texto", state.activeTool == PenTool.TEXT_BOX) {
                        onSelectTool(PenTool.TEXT_BOX)
                    }
                    ToolChip(Icons.Rounded.RadioButtonChecked, "Láser", state.activeTool == PenTool.LASER_POINTER) {
                        onSelectTool(PenTool.LASER_POINTER)
                    }

                    VerticalDivider(modifier = Modifier.height(24.dp).padding(horizontal = 4.dp))

                    // Quick Color Swatches
                    INK_COLOR_SWATCHES.forEach { argb ->
                        val selected = state.activeColorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(if (selected) 28.dp else 24.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) InkPrimary else Color.Black.copy(alpha = 0.25f),
                                    shape = CircleShape
                                )
                                .clickable { onSelectColor(argb) }
                        )
                    }

                    VerticalDivider(modifier = Modifier.height(24.dp).padding(horizontal = 4.dp))

                    // 3 Quick Stroke Width Dots
                    val widths = if (state.activeTool == PenTool.HIGHLIGHTER) {
                        listOf(18f to 10.dp, 28f to 14.dp, 40f to 18.dp)
                    } else {
                        listOf(2.8f to 8.dp, 5.2f to 12.dp, 9.5f to 16.dp)
                    }
                    widths.forEach { (w, dotSize) ->
                        val isSel = kotlin.math.abs(state.activeStrokeWidth - w) < 1.2f
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(if (isSel) InkPrimary.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { onSelectStrokeWidth(w) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(dotSize)
                                    .clip(CircleShape)
                                    .background(Color(state.activeColorArgb))
                            )
                        }
                    }

                    if (state.activeTool == PenTool.ERASER_STROKE || state.activeTool == PenTool.ERASER_AREA) {
                        Spacer(Modifier.width(4.dp))
                        FilterChip(
                            selected = state.activeTool == PenTool.ERASER_AREA,
                            onClick = {
                                onSelectTool(
                                    if (state.activeTool == PenTool.ERASER_AREA) PenTool.ERASER_STROKE else PenTool.ERASER_AREA
                                )
                            },
                            label = { Text(if (state.activeTool == PenTool.ERASER_AREA) "Zona" else "Trazo", fontSize = 11.sp) }
                        )
                    }

                    if (state.selectedElementCount > 0) {
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(
                            onClick = { canvasRef?.deleteSelectedElements() },
                            modifier = Modifier.height(32.dp)
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Borrar (${state.selectedElementCount})", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Capture Mode Banner
        if (state.isCaptureMode) {
            Surface(color = InkPrimary, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Arrastra un rectángulo sobre la zona que quieres capturar o recortar.",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    TextButton(onClick = { onToggleCaptureMode(false) }) {
                        Text("Cancelar", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 4. Main Canvas Area + Optional Right-Side Gemini AI Panel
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
                            }
                            canvasRef = this
                            onRegisterCanvasRef(this)
                        }
                    },
                    update = { view ->
                        view.setPhotoBitmapProvider(photoProvider)
                        view.bindPage(activePage, resetView = false)
                        view.setPdfBitmaps(
                            baseBitmap = state.pdfBaseBitmap,
                            tileBitmap = state.pdfTileBitmap,
                            tileWorldRect = state.pdfTileWorldRect
                        )
                        view.updateToolConfig(
                            tool = state.activeTool,
                            colorArgb = state.activeColorArgb,
                            strokeWidth = state.activeStrokeWidth,
                            shapeKind = state.activeShapeKind,
                            handwritingEnabled = state.isHandwritingEnabled,
                            stylusOnly = state.stylusOnlyMode,
                            captureMode = state.isCaptureMode
                        )
                    }
                )

                // Floating Exit Photo Focus pill when focused on a photo (up to 950%)
                if (state.isPhotoFocused) {
                    Surface(
                        color = InkPrimary,
                        shape = RoundedCornerShape(20.dp),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp)
                            .clickable { canvasRef?.resetZoomFitPage() }
                    ) {
                        Text(
                            "Enfoque de foto: ${state.zoomPercent}% (máx 950% del tamaño total) · Toca para volver",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }

                // Subtle bottom-center Page Navigation pill
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(24.dp),
                    shadowElevation = 4.dp,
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
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 6.dp
                ) {
                    aiSideSheetContent()
                }
            }
        }
    }
}

@Composable
private fun ToolChip(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) InkPrimary.copy(alpha = 0.14f) else Color.Transparent,
        border = if (selected) androidx.compose.foundation.BorderStroke(1.5.dp, InkPrimary) else null,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (selected) InkPrimary else Color(0xFF334155),
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) InkPrimary else Color(0xFF334155)
            )
        }
    }
}

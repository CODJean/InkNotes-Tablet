package com.inknotes.tablet.ui.editor

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.ShapeCategory
import com.inknotes.tablet.model.ShapeKind
import com.inknotes.tablet.ui.theme.LocalInkPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 8 rich curated color palettes (starting with "Estudio Vibrante" matching the user's reference).
 */
val STUDIO_COLOR_PALETTES: List<Pair<String, List<Long>>> = listOf(
    "Estudio Vibrante" to listOf(0xFFEF4444, 0xFFF59E0B, 0xFFFACC15, 0xFF2DD4BF, 0xFF3B82F6, 0xFF2563EB, 0xFF8B5CF6),
    "Tinta Clásica" to listOf(0xFF111827, 0xFF334155, 0xFF64748B, 0xFF1E3A8A, 0xFF0F766E, 0xFFB91C1C, 0xFF6D28D9),
    "Pastel Suave" to listOf(0xFFFDE68A, 0xFFA7F3D0, 0xFFBAE6FD, 0xFFDDD6FE, 0xFFFBCFE8, 0xFFFED7AA, 0xFFE2E8F0),
    "Neón Eléctrico" to listOf(0xFFFDE047, 0xFF4ADE80, 0xFF22D3EE, 0xFF818CF8, 0xFFA855F7, 0xFFFF6B9D, 0xFFFB923C),
    "Tierra y Bosque" to listOf(0xFF4A3728, 0xFF7C4A2D, 0xFFB45309, 0xFF3D6B59, 0xFF4D7C0F, 0xFFB85D43, 0xFF6B7280),
    "Océano y Cielo" to listOf(0xFF0C4A6E, 0xFF0369A1, 0xFF0284C7, 0xFF06B6D4, 0xFF14B8A6, 0xFF5EEAD4, 0xFF93C5FD),
    "Otoño Cálido" to listOf(0xFF7F1D1D, 0xFFDC2626, 0xFFEA580C, 0xFFD97706, 0xFFEAB308, 0xFF92400E, 0xFF78716C),
    "Monocromo Pro" to listOf(0xFF000000, 0xFF1F2937, 0xFF4B5563, 0xFF6B7280, 0xFF9CA3AF, 0xFFD1D5DB, 0xFFFFFFFF)
)

private val CAPSULE_BG = Color(0xFF23252A)
private val CAPSULE_BORDER = Color(0xFF3A3D45)

private fun isLightColor(argb: Long): Boolean {
    val r = ((argb shr 16) and 0xFF) / 255.0
    val g = ((argb shr 8) and 0xFF) / 255.0
    val b = (argb and 0xFF) / 255.0
    return (0.299 * r + 0.587 * g + 0.114 * b) > 0.60
}

/**
 * Dual-capsule floating studio toolbar modeled after the user's reference image:
 * - Left capsule: realistic vector-illustrated tools rising from bottom edge + drag grip + size pill + customize gear.
 * - Right capsule: 2×5 circular color grid with active checkmark, rainbow color wheel disc,
 *   custom hollow ring slot, 9-dot palette library icon, and bottom palette pager dots.
 */
@Composable
fun NaturalStudioFloatingDock(
    visibleTools: List<PenTool>,
    activeTool: PenTool,
    activeShapeKind: ShapeKind,
    activeColorArgb: Long,
    activeStrokeWidth: Float,
    activeEraserWidth: Float,
    eraseHighlighterOnly: Boolean,
    customColors: List<Long>,
    activePaletteIndex: Int,
    compact: Boolean,
    offsetXPx: Int,
    offsetYPx: Int,
    onDragDelta: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onDoubleTapReset: () -> Unit,
    onSelectTool: (PenTool) -> Unit,
    onOpenActiveToolStudio: () -> Unit,
    onOpenCustomize: () -> Unit,
    onHideToolbar: () -> Unit,
    onSelectColor: (Long) -> Unit,
    onOpenColorWheel: () -> Unit,
    onSelectPalette: (Int) -> Unit
) {
    val palIdx = activePaletteIndex.coerceIn(0, STUDIO_COLOR_PALETTES.lastIndex)
    val paletteColors = STUDIO_COLOR_PALETTES[palIdx].second
    val capsuleHeight = if (compact) 68.dp else 80.dp
    val toolSlotWidth = if (compact) 34.dp else 40.dp
    val swatchSize = if (compact) 23.dp else 27.dp
    val isEraser = activeTool == PenTool.ERASER_STROKE || activeTool == PenTool.ERASER_AREA

    Row(
        modifier = Modifier
            .offset { IntOffset(offsetXPx, offsetYPx) }
            .widthIn(max = 920.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // LEFT CAPSULE — Realistic Illustrated Writing Tools
        Surface(
            color = CAPSULE_BG.copy(alpha = 0.96f),
            shape = RoundedCornerShape(22.dp),
            shadowElevation = 10.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, CAPSULE_BORDER),
            modifier = Modifier.weight(1f, fill = false)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(capsuleHeight)
                    .padding(horizontal = 6.dp)
            ) {
                // Drag Grip Handle (drag to move dock anywhere, double-tap to re-center)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(width = 24.dp, height = capsuleHeight - 12.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragEnd = { onDragEnd() },
                                onDragCancel = { onDragEnd() },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    onDragDelta(dragAmount.x, dragAmount.y)
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = { onDoubleTapReset() })
                        }
                ) {
                    Icon(
                        Icons.Rounded.DragIndicator,
                        contentDescription = "Arrastrar barra",
                        tint = Color(0xFF9CA3AF),
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Illustrated tool row clipped to the capsule bottom edge
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxHeight()
                        .horizontalScroll(rememberScrollState())
                        .clipToBounds()
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
                ) {
                    visibleTools.forEach { tool ->
                        val isSelected = if (tool == PenTool.ERASER_STROKE) {
                            isEraser
                        } else {
                            activeTool == tool
                        }
                        val liftY by animateDpAsState(
                            targetValue = if (isSelected) 0.dp else 13.dp,
                            label = "toolLift"
                        )
                        Box(
                            contentAlignment = Alignment.BottomCenter,
                            modifier = Modifier
                                .width(toolSlotWidth)
                                .fillMaxHeight()
                                .clickable {
                                    if (isSelected) onOpenActiveToolStudio() else onSelectTool(tool)
                                }
                        ) {
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 2.dp)
                                        .width(24.dp)
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (tool == PenTool.ERASER_STROKE && eraseHighlighterOnly) Color(0xFFF59E0B)
                                            else Color(activeColorArgb).takeIf { !isEraser } ?: Color(0xFF93C5FD)
                                        )
                                )
                            }
                            NaturalToolIllustration(
                                tool = tool,
                                activeColor = Color(activeColorArgb),
                                isSelected = isSelected,
                                compact = compact,
                                modifier = Modifier
                                    .offset(y = liftY)
                                    .size(width = toolSlotWidth - 2.dp, height = capsuleHeight - 4.dp)
                            )
                            if (tool == PenTool.SHAPES && isSelected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 4.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF3B82F6))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        activeShapeKind.label.take(3),
                                        fontSize = 7.sp,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.width(4.dp))

                // Compact width pill + customize gear + hide button stacked cleanly
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(end = 2.dp)
                ) {
                    val widthText = if (isEraser) {
                        "${activeEraserWidth.roundToInt()}pt"
                    } else if (activeStrokeWidth < 10f) {
                        String.format(java.util.Locale.US, "%.1f", activeStrokeWidth)
                    } else {
                        "${activeStrokeWidth.roundToInt()}"
                    }
                    Surface(
                        color = Color(0xFF34373F),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.clickable { onOpenActiveToolStudio() }
                    ) {
                        Text(
                            text = if (isEraser) widthText else "${widthText}pt",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE5E7EB),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onOpenCustomize,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = "Personalizar barra",
                                tint = Color(0xFFCBD5E1),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        IconButton(
                            onClick = onHideToolbar,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "Ocultar barra de herramientas",
                                tint = Color(0xFFCBD5E1),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }

        // RIGHT CAPSULE — 2×5 Color Grid + Rainbow Wheel + 9-Dot Library + Pager Dots
        Surface(
            color = CAPSULE_BG.copy(alpha = 0.96f),
            shape = RoundedCornerShape(22.dp),
            shadowElevation = 10.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, CAPSULE_BORDER),
            modifier = Modifier.pointerInput(palIdx) {
                var accumX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { accumX = 0f },
                    onDragEnd = {
                        if (accumX < -42f) {
                            onSelectPalette((palIdx + 1) % STUDIO_COLOR_PALETTES.size)
                        } else if (accumX > 42f) {
                            onSelectPalette((palIdx - 1 + STUDIO_COLOR_PALETTES.size) % STUDIO_COLOR_PALETTES.size)
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        accumX += dragAmount
                    }
                )
            }
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .height(capsuleHeight)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                val gap = if (compact) 5.dp else 7.dp
                // Row 1: 4 swatches + Rainbow Color Wheel
                Row(
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    (0..3).forEach { i ->
                        val c = paletteColors.getOrElse(i) { 0xFF111827 }
                        PaletteSwatchCircle(
                            colorArgb = c,
                            selected = activeColorArgb == c,
                            size = swatchSize,
                            onClick = { onSelectColor(c) }
                        )
                    }
                    // Rainbow Color Wheel Disc
                    Box(
                        modifier = Modifier
                            .size(swatchSize)
                            .clip(CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                            .clickable(onClick = onOpenColorWheel)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                brush = Brush.sweepGradient(
                                    listOf(
                                        Color(0xFFFF0000),
                                        Color(0xFFFFFF00),
                                        Color(0xFF00FF00),
                                        Color(0xFF00FFFF),
                                        Color(0xFF0000FF),
                                        Color(0xFFFF00FF),
                                        Color(0xFFFF0000)
                                    )
                                )
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(Color.White, Color.Transparent),
                                    radius = size.minDimension * 0.50f
                                )
                            )
                        }
                    }
                }

                Spacer(Modifier.height(if (compact) 4.dp else 5.dp))

                // Row 2: 3 swatches + Custom color/ring slot + 9-dot Palette Library icon
                Row(
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    (4..6).forEach { i ->
                        val c = paletteColors.getOrElse(i) { 0xFF2563EB }
                        PaletteSwatchCircle(
                            colorArgb = c,
                            selected = activeColorArgb == c,
                            size = swatchSize,
                            onClick = { onSelectColor(c) }
                        )
                    }
                    // Custom color hollow ring slot (shows latest custom color if saved)
                    val customSlot = customColors.firstOrNull()
                    if (customSlot != null) {
                        PaletteSwatchCircle(
                            colorArgb = customSlot,
                            selected = activeColorArgb == customSlot,
                            size = swatchSize,
                            onClick = { onSelectColor(customSlot) }
                        )
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(swatchSize)
                                .clip(CircleShape)
                                .border(1.4.dp, Color(0xFF6B7280), CircleShape)
                                .clickable(onClick = onOpenColorWheel)
                        ) {
                            Text("+", fontSize = 12.sp, color = Color(0xFF9CA3AF), fontWeight = FontWeight.Bold)
                        }
                    }
                    // 9-dot Colorful Palette Library Button
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(swatchSize)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenColorWheel)
                    ) {
                        val dotColors = listOf(
                            Color(0xFFEF4444), Color(0xFFF59E0B), Color(0xFFFACC15),
                            Color(0xFF22C55E), Color(0xFF06B6D4), Color(0xFF3B82F6),
                            Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFFF97316)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (r in 0..2) {
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    for (c in 0..2) {
                                        Box(
                                            Modifier
                                                .size(if (compact) 4.dp else 5.dp)
                                                .clip(CircleShape)
                                                .background(dotColors[r * 3 + c])
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(if (compact) 2.dp else 3.dp))

                // Bottom Palette Pager Dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    STUDIO_COLOR_PALETTES.indices.forEach { idx ->
                        val active = idx == palIdx
                        Box(
                            modifier = Modifier
                                .size(if (active) 5.dp else 4.dp)
                                .clip(CircleShape)
                                .background(if (active) Color.White else Color(0xFF6B7280))
                                .clickable { onSelectPalette(idx) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaletteSwatchCircle(
    colorArgb: Long,
    selected: Boolean,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    val light = isLightColor(colorArgb)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(colorArgb))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) Color.White else if (light) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.22f),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    ) {
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = "Color activo",
                tint = if (light) Color(0xFF111827) else Color.White,
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}

/**
 * Multi-layered vector illustrations of real writing tools inside the floating dark dock,
 * inspired directly by the user's screenshot.
 */
@Composable
fun NaturalToolIllustration(
    tool: PenTool,
    activeColor: Color,
    isSelected: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val bodyW = w * 0.54f
        val bodyLeft = cx - bodyW / 2f
        val tint = if (isSelected) activeColor else Color(0xFFCBD5E1)

        when (tool) {
            PenTool.FOUNTAIN_PEN -> {
                // Blue tapered fountain/brush pen barrel + metallic ferrule + active ink brush tip
                drawRoundRect(Color(0xFF60A5FA), Offset(bodyLeft, h * 0.44f), Size(bodyW, h * 0.62f), CornerRadius(3f, 3f))
                drawRect(Color(0xFF3B82F6), Offset(cx, h * 0.44f), Size(bodyW / 2f, h * 0.62f))
                drawRect(Color(0xFFCBD5E1), Offset(bodyLeft - 1f, h * 0.34f), Size(bodyW + 2f, h * 0.11f))
                drawRect(Color(0xFF94A3B8), Offset(cx, h * 0.34f), Size(bodyW / 2f + 1f, h * 0.11f))
                val tip = Path().apply {
                    moveTo(bodyLeft + bodyW * 0.18f, h * 0.34f)
                    quadraticTo(bodyLeft + bodyW * 0.05f, h * 0.17f, cx, h * 0.05f)
                    quadraticTo(bodyLeft + bodyW * 0.95f, h * 0.17f, bodyLeft + bodyW * 0.82f, h * 0.34f)
                    close()
                }
                drawPath(tip, if (isSelected) activeColor else Color(0xFF93C5FD))
                drawLine(Color.White.copy(alpha = 0.5f), Offset(cx - 1.5f, h * 0.12f), Offset(cx - 1.5f, h * 0.28f), 1.5f)
            }

            PenTool.HIGHLIGHTER -> {
                // Flat chisel highlighter with vibrant angled translucent nib
                drawRect(Color(0xFF334155), Offset(bodyLeft - 1f, h * 0.42f), Size(bodyW + 2f, h * 0.64f))
                drawRect(Color(0xFF1E293B), Offset(cx, h * 0.42f), Size(bodyW / 2f + 1f, h * 0.64f))
                drawRect(Color(0xFFE2E8F0), Offset(bodyLeft - 2f, h * 0.28f), Size(bodyW + 4f, h * 0.14f))
                val nibColor = if (isSelected) activeColor else Color(0xFFFDE047)
                val nib = Path().apply {
                    moveTo(bodyLeft, h * 0.28f)
                    lineTo(bodyLeft, h * 0.13f)
                    lineTo(bodyLeft + bodyW, h * 0.07f)
                    lineTo(bodyLeft + bodyW, h * 0.28f)
                    close()
                }
                drawPath(nib, nibColor)
                drawRect(nibColor.copy(alpha = 0.85f), Offset(bodyLeft - 1f, h * 0.54f), Size(bodyW + 2f, h * 0.09f))
            }

            PenTool.BRUSH_PEN -> {
                // Artist round brush with sage/lime ferrule and soft tapered hair tip
                drawRect(Color(0xFF475569), Offset(bodyLeft + 1f, h * 0.42f), Size(bodyW - 2f, h * 0.64f))
                drawRect(Color(0xFF84CC16), Offset(bodyLeft, h * 0.30f), Size(bodyW, h * 0.13f))
                val hairs = Path().apply {
                    moveTo(bodyLeft + 2f, h * 0.30f)
                    quadraticTo(cx - bodyW * 0.55f, h * 0.14f, cx, h * 0.04f)
                    quadraticTo(cx + bodyW * 0.55f, h * 0.14f, bodyLeft + bodyW - 2f, h * 0.30f)
                    close()
                }
                drawPath(hairs, tint)
            }

            PenTool.PENCIL -> {
                // Realistic sharpened wooden graphite pencil (cedar cone + hexagonal painted barrel + graphite lead)
                val leftBarrel = bodyLeft
                val barrelH = h * 0.64f
                val third = bodyW / 3f
                drawRect(Color(0xFF5C4033), Offset(leftBarrel, h * 0.40f), Size(third, barrelH))
                drawRect(Color(0xFF7B5747), Offset(leftBarrel + third, h * 0.40f), Size(third, barrelH))
                drawRect(Color(0xFF463026), Offset(leftBarrel + third * 2f, h * 0.40f), Size(third, barrelH))
                // Scalloped sharpened cedar wood cone
                val woodCone = Path().apply {
                    moveTo(cx, h * 0.06f)
                    lineTo(leftBarrel, h * 0.40f)
                    lineTo(leftBarrel + third * 0.5f, h * 0.44f)
                    lineTo(leftBarrel + third, h * 0.39f)
                    lineTo(leftBarrel + third * 1.5f, h * 0.44f)
                    lineTo(leftBarrel + third * 2f, h * 0.39f)
                    lineTo(leftBarrel + third * 2.5f, h * 0.44f)
                    lineTo(leftBarrel + bodyW, h * 0.40f)
                    close()
                }
                drawPath(woodCone, Color(0xFFDDA15E))
                // Light grain highlight stripe on wood
                drawLine(Color(0xFFEFC58E), Offset(cx - 2f, h * 0.14f), Offset(leftBarrel + third, h * 0.39f), 2f)
                // Dark graphite lead tip
                val lead = Path().apply {
                    moveTo(cx, h * 0.05f)
                    lineTo(cx - bodyW * 0.18f, h * 0.18f)
                    lineTo(cx + bodyW * 0.18f, h * 0.18f)
                    close()
                }
                drawPath(lead, if (isSelected) activeColor else Color(0xFF1F2937))
            }

            PenTool.CALLIGRAPHY_PEN -> {
                // Classic black/silver calligraphy pen with split metallic angled nib
                drawRect(Color(0xFF1F2937), Offset(bodyLeft, h * 0.42f), Size(bodyW, h * 0.64f))
                drawRect(Color(0xFFE5E7EB), Offset(bodyLeft, h * 0.52f), Size(bodyW, h * 0.08f))
                drawRect(Color(0xFFE5E7EB), Offset(bodyLeft, h * 0.68f), Size(bodyW, h * 0.05f))
                val nib = Path().apply {
                    moveTo(bodyLeft + 2f, h * 0.42f)
                    lineTo(cx - bodyW * 0.32f, h * 0.22f)
                    lineTo(cx, h * 0.06f)
                    lineTo(cx + bodyW * 0.32f, h * 0.22f)
                    lineTo(bodyLeft + bodyW - 2f, h * 0.42f)
                    close()
                }
                drawPath(nib, Color(0xFFD1D5DB))
                drawLine(Color(0xFF111827), Offset(cx, h * 0.07f), Offset(cx, h * 0.25f), 1.5f)
                drawCircle(Color(0xFF111827), 2.5f, Offset(cx, h * 0.26f))
            }

            PenTool.BALLPOINT_PEN -> {
                // Technical stepped fineliner / ballpoint pen
                drawRect(Color(0xFF6B7280), Offset(bodyLeft + 1f, h * 0.38f), Size(bodyW - 2f, h * 0.68f))
                drawRect(Color(0xFF9CA3AF), Offset(bodyLeft + 1f, h * 0.38f), Size(bodyW * 0.35f, h * 0.68f))
                drawRect(Color(0xFF374151), Offset(bodyLeft - 1f, h * 0.28f), Size(bodyW + 2f, h * 0.11f))
                drawRect(Color(0xFFD1D5DB), Offset(cx - 3.5f, h * 0.13f), Size(7f, h * 0.15f))
                drawCircle(tint, 3.2f, Offset(cx, h * 0.10f))
            }

            PenTool.SHAPES -> {
                // Striped purple/slate studio stylus topped with a geometric triangle badge
                drawRect(Color(0xFF6D28D9), Offset(bodyLeft, h * 0.40f), Size(bodyW, h * 0.66f))
                drawRect(Color(0xFF8B5CF6), Offset(bodyLeft, h * 0.40f), Size(bodyW * 0.4f, h * 0.66f))
                drawRect(Color(0xFFE5E7EB), Offset(bodyLeft, h * 0.56f), Size(bodyW, h * 0.06f))
                val geo = Path().apply {
                    moveTo(cx, h * 0.07f)
                    lineTo(bodyLeft - 1f, h * 0.36f)
                    lineTo(bodyLeft + bodyW + 1f, h * 0.36f)
                    close()
                }
                drawPath(geo, if (isSelected) activeColor else Color(0xFFC4B5FD))
                drawPath(geo, Color.White.copy(alpha = 0.7f), style = Stroke(1.4f))
            }

            PenTool.ERASER_STROKE, PenTool.ERASER_AREA -> {
                // Sleeved two-tone studio rubber eraser (mint/white sleeve + coral rubber tip)
                drawRoundRect(Color(0xFF5EEAD4), Offset(bodyLeft - 1f, h * 0.38f), Size(bodyW + 2f, h * 0.66f), CornerRadius(3f, 3f))
                drawRect(Color(0xFF14B8A6), Offset(cx, h * 0.38f), Size(bodyW / 2f + 1f, h * 0.66f))
                drawRoundRect(Color(0xFFFDA4AF), Offset(bodyLeft, h * 0.11f), Size(bodyW, h * 0.29f), CornerRadius(6f, 6f))
                drawRect(Color(0xFFFFFFFF), Offset(bodyLeft - 1f, h * 0.36f), Size(bodyW + 2f, h * 0.06f))
            }

            PenTool.LASSO -> {
                // Dashed selection wand
                val r = bodyW * 0.46f
                drawRect(Color(0xFF38BDF8), Offset(cx - 2.5f, h * 0.48f), Size(5f, h * 0.58f))
                drawCircle(
                    color = if (isSelected) Color(0xFF38BDF8) else Color(0xFF94A3B8),
                    radius = r,
                    center = Offset(cx, h * 0.29f),
                    style = Stroke(width = 3f)
                )
            }

            PenTool.TEXT_BOX -> {
                // Clean typography stylus bar with "T" crest
                drawRect(Color(0xFF94A3B8), Offset(cx - 3f, h * 0.30f), Size(6f, h * 0.76f))
                drawRoundRect(
                    if (isSelected) activeColor else Color(0xFFE5E7EB),
                    Offset(bodyLeft - 2f, h * 0.12f),
                    Size(bodyW + 4f, h * 0.22f),
                    CornerRadius(4f, 4f)
                )
                drawLine(Color(0xFF111827), Offset(bodyLeft + 4f, h * 0.18f), Offset(bodyLeft + bodyW - 4f, h * 0.18f), 2.5f)
                drawLine(Color(0xFF111827), Offset(cx, h * 0.18f), Offset(cx, h * 0.30f), 2.5f)
            }

            PenTool.LASER_POINTER -> {
                // Sleek metallic wand with glowing ruby emitter tip
                drawRect(Color(0xFF334155), Offset(bodyLeft + 2f, h * 0.34f), Size(bodyW - 4f, h * 0.72f))
                drawRect(Color(0xFFCBD5E1), Offset(bodyLeft + 2f, h * 0.26f), Size(bodyW - 4f, h * 0.09f))
                drawCircle(Color(0xFFEF4444).copy(alpha = 0.35f), bodyW * 0.45f, Offset(cx, h * 0.15f))
                drawCircle(Color(0xFFEF4444), bodyW * 0.25f, Offset(cx, h * 0.15f))
                drawCircle(Color.White, bodyW * 0.09f, Offset(cx, h * 0.15f))
            }
        }
    }
}

/**
 * Minimal bottom-center dark action pill matching the reference screenshot: Eraser, Undo, Redo.
 */
@Composable
fun BottomQuickActionPill(
    isEraserActive: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onToggleEraser: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF2B2D33).copy(alpha = 0.88f),
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 6.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(onClick = onToggleEraser, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Rounded.AutoFixOff,
                    contentDescription = "Borrador rápido",
                    tint = if (isEraserActive) Color(0xFFFDA4AF) else Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = "Deshacer",
                    tint = if (canUndo) Color.White else Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.AutoMirrored.Rounded.Redo,
                    contentDescription = "Rehacer",
                    tint = if (canRedo) Color.White else Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Subtle right-edge tick-mark ruler scrubber (matching the reference photo's right edge)
 * to glance at progress and jump quickly across pages by dragging up/down.
 */
@Composable
fun RightEdgePageRulerScrubber(
    currentPageIndex: Int,
    totalPages: Int,
    onJumpToPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (totalPages <= 1) return
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val activeFraction = if (isDragging) dragFraction else {
        currentPageIndex.toFloat() / (totalPages - 1).coerceAtLeast(1)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        if (isDragging) {
            val targetIdx = (dragFraction * (totalPages - 1)).roundToInt().coerceIn(0, totalPages - 1)
            Surface(
                color = CAPSULE_BG.copy(alpha = 0.92f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.padding(end = 6.dp)
            ) {
                Text(
                    "Pág. ${targetIdx + 1} / $totalPages",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .width(20.dp)
                .fillMaxHeight(0.68f)
                .pointerInput(totalPages) {
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            dragFraction = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            val idx = (dragFraction * (totalPages - 1)).roundToInt().coerceIn(0, totalPages - 1)
                            isDragging = false
                            onJumpToPage(idx)
                        },
                        onDragCancel = { isDragging = false },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val tickCount = 34
                for (i in 0..tickCount) {
                    val y = (size.height * i) / tickCount
                    val major = i % 5 == 0
                    val xStart = if (major) size.width * 0.28f else size.width * 0.56f
                    drawLine(
                        color = Color(0xFF94A3B8).copy(alpha = if (major) 0.7f else 0.35f),
                        start = Offset(xStart, y),
                        end = Offset(size.width - 2f, y),
                        strokeWidth = if (major) 2f else 1.2f
                    )
                }
                val thumbY = (size.height * activeFraction).coerceIn(8f, size.height - 8f)
                drawCircle(Color(0xFF818CF8), 7f, Offset(size.width * 0.5f, thumbY))
                drawCircle(Color.White, 3.2f, Offset(size.width * 0.5f, thumbY))
            }
        }
    }
}

@Composable
fun CollapsedToolbarRestorePill(
    activeTool: PenTool,
    activeColorArgb: Long,
    onShowToolbar: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CAPSULE_BG.copy(alpha = 0.90f),
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 6.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, CAPSULE_BORDER),
        modifier = modifier.clickable(onClick = onShowToolbar)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color(activeColorArgb))
                    .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
            )
            Text(
                activeTool.label,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Mostrar barra",
                color = Color(0xFFCBD5E1),
                fontSize = 11.sp
            )
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Mostrar barra de herramientas",
                tint = Color.White,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

/**
 * Dialog to customize the floating toolbar: reorder tools, show/hide tools,
 * toggle compact mode, bottom mini pill, and quick position presets.
 */
@Composable
fun ToolbarCustomizeDialog(
    allToolsOrdered: List<PenTool>,
    hiddenChecker: (PenTool) -> Boolean,
    compactToolbar: Boolean,
    showBottomMiniPill: Boolean,
    onMoveTool: (PenTool, Int) -> Unit,
    onToggleToolVisible: (PenTool) -> Unit,
    onToggleCompact: (Boolean) -> Unit,
    onToggleBottomMiniPill: (Boolean) -> Unit,
    onResetPosition: () -> Unit,
    onMoveToBottom: () -> Unit,
    onHideToolbarNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalInkPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = palette.cardBg,
            modifier = Modifier.width(460.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Personalizar barra de herramientas", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    "Arrastra la barra desde el icono ⋮⋮ para moverla a cualquier lado. Doble toque para centrar.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onResetPosition, modifier = Modifier.weight(1f)) {
                        Text("Posición arriba", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = onMoveToBottom, modifier = Modifier.weight(1f)) {
                        Text("Posición abajo", fontSize = 12.sp)
                    }
                }
                OutlinedButton(
                    onClick = { onHideToolbarNow(); onDismiss() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ocultar barra flotante ahora", fontSize = 12.sp)
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Tamaño compacto", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Switch(checked = compactToolbar, onCheckedChange = onToggleCompact)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Cápsula inferior (Borrar / Deshacer)", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Switch(checked = showBottomMiniPill, onCheckedChange = onToggleBottomMiniPill)
                }

                HorizontalDivider()
                Text("Orden y visibilidad de herramientas", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)

                allToolsOrdered.forEachIndexed { idx, tool ->
                    val hidden = hiddenChecker(tool)
                    Surface(
                        color = palette.libraryBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                NaturalToolIllustration(
                                    tool = tool,
                                    activeColor = palette.primaryAccent,
                                    isSelected = !hidden,
                                    compact = true,
                                    modifier = Modifier.size(width = 24.dp, height = 34.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    tool.label,
                                    fontSize = 13.sp,
                                    color = if (hidden) palette.textSecondary else palette.textPrimary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onMoveTool(tool, -1) },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Mover izquierda", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { onMoveTool(tool, +1) },
                                    enabled = idx < allToolsOrdered.lastIndex,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Rounded.ArrowForward, contentDescription = "Mover derecha", modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { onToggleToolVisible(tool) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        if (hidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Mostrar/Ocultar",
                                        tint = if (hidden) palette.textSecondary else palette.primaryAccent,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(onClick = onDismiss) { Text("Listo") }
                }
            }
        }
    }
}

/**
 * Categorized visual gallery of all 24 vector shapes (including filled block arrows,
 * IEEE resistors, capacitors, inductors, diodes, DC source, GND, 2D axes, sine waves,
 * stars, diamonds, pentagons, hexagons, cylinders, and speech callouts).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShapeStudioDialog(
    activeShapeKind: ShapeKind,
    activeColorArgb: Long,
    shapeFillEnabled: Boolean,
    onToggleShapeFill: (Boolean) -> Unit,
    onSelectShape: (ShapeKind) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalInkPalette.current
    var selectedCategory by remember { mutableStateOf(activeShapeKind.category) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = palette.cardBg,
            modifier = Modifier.width(520.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Biblioteca de Figuras (24)", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Relleno suave", fontSize = 12.sp)
                        Spacer(Modifier.width(6.dp))
                        Switch(checked = shapeFillEnabled, onCheckedChange = onToggleShapeFill)
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ShapeCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.labelEs, fontSize = 12.sp) }
                        )
                    }
                }

                val shapesInCat = ShapeKind.entries.filter { it.category == selectedCategory }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    shapesInCat.forEach { kind ->
                        val selected = kind == activeShapeKind
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) palette.primaryAccent.copy(alpha = 0.14f) else palette.libraryBg,
                            border = androidx.compose.foundation.BorderStroke(
                                if (selected) 2.dp else 1.dp,
                                if (selected) palette.primaryAccent else palette.borderSubtle
                            ),
                            modifier = Modifier
                                .width(108.dp)
                                .clickable { onSelectShape(kind); onDismiss() }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(8.dp)
                            ) {
                                Canvas(modifier = Modifier.size(width = 72.dp, height = 46.dp)) {
                                    drawShapePreview(kind, Color(activeColorArgb), shapeFillEnabled && kind.isClosedFillable)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    kind.label,
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = palette.textPrimary
                                )
                            }
                        }
                    }
                }

                Text(
                    "Tip: Con cualquier pluma también puedes dibujar y mantener 0.5 s para convertir resistencias, bobinas, ondas, flechas, estrellas, rombos y hexágonos automáticamente.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cerrar") }
                }
            }
        }
    }
}

private fun DrawScope.drawShapePreview(kind: ShapeKind, color: Color, fill: Boolean) {
    val pad = 6f
    val l = pad
    val t = pad
    val r = size.width - pad
    val b = size.height - pad
    val w = r - l
    val h = b - t
    val cx = size.width / 2f
    val cy = size.height / 2f
    val stroke = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val fillColor = color.copy(alpha = kind.preferredFillAlpha)

    fun poly(sides: Int): Path = Path().apply {
        for (i in 0 until sides) {
            val a = -PI / 2.0 + 2.0 * PI * i / sides
            val px = cx + (w * 0.48f * cos(a)).toFloat()
            val py = cy + (h * 0.48f * sin(a)).toFloat()
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }

    when (kind) {
        ShapeKind.LINE -> drawLine(color, Offset(l, b), Offset(r, t), 2.8f, StrokeCap.Round)
        ShapeKind.RECTANGLE -> {
            if (fill) drawRect(fillColor, Offset(l, t), Size(w, h))
            drawRect(color, Offset(l, t), Size(w, h), style = stroke)
        }
        ShapeKind.ROUNDED_RECT -> {
            if (fill) drawRoundRect(fillColor, Offset(l, t), Size(w, h), CornerRadius(10f, 10f))
            drawRoundRect(color, Offset(l, t), Size(w, h), CornerRadius(10f, 10f), style = stroke)
        }
        ShapeKind.OVAL -> {
            if (fill) drawOval(fillColor, Offset(l, t), Size(w, h))
            drawOval(color, Offset(l, t), Size(w, h), style = stroke)
        }
        ShapeKind.TRIANGLE -> {
            val p = Path().apply { moveTo(cx, t); lineTo(r, b); lineTo(l, b); close() }
            if (fill) drawPath(p, fillColor)
            drawPath(p, color, style = stroke)
        }
        ShapeKind.RIGHT_TRIANGLE -> {
            val p = Path().apply { moveTo(l, t); lineTo(l, b); lineTo(r, b); close() }
            if (fill) drawPath(p, fillColor)
            drawPath(p, color, style = stroke)
        }
        ShapeKind.DIAMOND -> {
            val p = Path().apply { moveTo(cx, t); lineTo(r, cy); lineTo(cx, b); lineTo(l, cy); close() }
            if (fill) drawPath(p, fillColor)
            drawPath(p, color, style = stroke)
        }
        ShapeKind.PARALLELOGRAM -> {
            val sk = w * 0.2f
            val p = Path().apply { moveTo(l + sk, t); lineTo(r, t); lineTo(r - sk, b); lineTo(l, b); close() }
            if (fill) drawPath(p, fillColor)
            drawPath(p, color, style = stroke)
        }
        ShapeKind.PENTAGON -> {
            val p = poly(5); if (fill) drawPath(p, fillColor); drawPath(p, color, style = stroke)
        }
        ShapeKind.HEXAGON -> {
            val p = poly(6); if (fill) drawPath(p, fillColor); drawPath(p, color, style = stroke)
        }
        ShapeKind.STAR -> {
            val p = Path().apply {
                for (i in 0 until 10) {
                    val a = -PI / 2.0 + PI * i / 5.0
                    val s = if (i % 2 == 0) 1.0 else 0.40
                    val px = cx + (min(w, h) * 0.52f * s * cos(a)).toFloat()
                    val py = cy + (min(w, h) * 0.52f * s * sin(a)).toFloat()
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            if (fill) drawPath(p, fillColor)
            drawPath(p, color, style = stroke)
        }
        ShapeKind.ARROW -> {
            drawLine(color, Offset(l, cy), Offset(r, cy), 2.8f, StrokeCap.Round)
            drawLine(color, Offset(r, cy), Offset(r - 12f, cy - 8f), 2.8f, StrokeCap.Round)
            drawLine(color, Offset(r, cy), Offset(r - 12f, cy + 8f), 2.8f, StrokeCap.Round)
        }
        ShapeKind.DOUBLE_ARROW -> {
            drawLine(color, Offset(l, cy), Offset(r, cy), 2.8f, StrokeCap.Round)
            drawLine(color, Offset(r, cy), Offset(r - 11f, cy - 7f), 2.6f, StrokeCap.Round)
            drawLine(color, Offset(r, cy), Offset(r - 11f, cy + 7f), 2.6f, StrokeCap.Round)
            drawLine(color, Offset(l, cy), Offset(l + 11f, cy - 7f), 2.6f, StrokeCap.Round)
            drawLine(color, Offset(l, cy), Offset(l + 11f, cy + 7f), 2.6f, StrokeCap.Round)
        }
        ShapeKind.BLOCK_ARROW -> {
            val neck = r - w * 0.34f
            val p = Path().apply {
                moveTo(l, cy - h * 0.16f); lineTo(neck, cy - h * 0.16f)
                lineTo(neck, t + 2f); lineTo(r, cy)
                lineTo(neck, b - 2f); lineTo(neck, cy + h * 0.16f)
                lineTo(l, cy + h * 0.16f); close()
            }
            if (fill) drawPath(p, fillColor)
            drawPath(p, color, style = stroke)
        }
        ShapeKind.RESISTOR -> {
            val p = Path().apply {
                moveTo(l, cy); lineTo(l + w * 0.18f, cy)
                for (i in 0 until 6) {
                    val tx = l + w * (0.18f + 0.64f * ((i + 0.5f) / 6f))
                    val ty = cy + if (i % 2 == 0) -h * 0.28f else h * 0.28f
                    lineTo(tx, ty)
                }
                lineTo(l + w * 0.82f, cy); lineTo(r, cy)
            }
            drawPath(p, color, style = stroke)
        }
        ShapeKind.CAPACITOR -> {
            drawLine(color, Offset(l, cy), Offset(cx - 5f, cy), 2.6f)
            drawLine(color, Offset(cx - 5f, t + 4f), Offset(cx - 5f, b - 4f), 2.8f)
            drawLine(color, Offset(cx + 5f, t + 4f), Offset(cx + 5f, b - 4f), 2.8f)
            drawLine(color, Offset(cx + 5f, cy), Offset(r, cy), 2.6f)
        }
        ShapeKind.INDUCTOR -> {
            val p = Path().apply {
                moveTo(l, cy); lineTo(l + w * 0.14f, cy)
                var cur = l + w * 0.14f
                val step = (w * 0.72f) / 4f
                repeat(4) {
                    cubicTo(cur + step * 0.2f, t, cur + step * 0.8f, t, cur + step, cy)
                    cur += step
                }
                lineTo(r, cy)
            }
            drawPath(p, color, style = stroke)
        }
        ShapeKind.DIODE -> {
            val ax = l + w * 0.28f; val bx = l + w * 0.72f
            val p = Path().apply { moveTo(ax, t + 4f); lineTo(bx, cy); lineTo(ax, b - 4f); close() }
            if (fill) drawPath(p, fillColor)
            drawLine(color, Offset(l, cy), Offset(ax, cy), 2.4f)
            drawPath(p, color, style = stroke)
            drawLine(color, Offset(bx, t + 4f), Offset(bx, b - 4f), 2.8f)
            drawLine(color, Offset(bx, cy), Offset(r, cy), 2.4f)
        }
        ShapeKind.VOLTAGE_SOURCE -> {
            val rad = min(w, h) * 0.36f
            if (fill) drawCircle(fillColor, rad, Offset(cx, cy))
            drawLine(color, Offset(l, cy), Offset(cx - rad, cy), 2.4f)
            drawLine(color, Offset(cx + rad, cy), Offset(r, cy), 2.4f)
            drawCircle(color, rad, Offset(cx, cy), style = stroke)
            drawLine(color, Offset(cx + 2f, cy), Offset(cx + 8f, cy), 2f)
            drawLine(color, Offset(cx + 5f, cy - 3f), Offset(cx + 5f, cy + 3f), 2f)
            drawLine(color, Offset(cx - 8f, cy), Offset(cx - 2f, cy), 2f)
        }
        ShapeKind.GROUND -> {
            drawLine(color, Offset(cx, t), Offset(cx, cy), 2.6f)
            drawLine(color, Offset(cx - 18f, cy), Offset(cx + 18f, cy), 2.6f)
            drawLine(color, Offset(cx - 12f, cy + 7f), Offset(cx + 12f, cy + 7f), 2.4f)
            drawLine(color, Offset(cx - 6f, cy + 14f), Offset(cx + 6f, cy + 14f), 2.2f)
        }
        ShapeKind.AXES_2D -> {
            drawLine(color, Offset(l + 4f, b - 2f), Offset(l + 4f, t + 2f), 2.6f)
            drawLine(color, Offset(l + 4f, b - 2f), Offset(r - 2f, b - 2f), 2.6f)
            drawLine(color, Offset(l + 4f, t + 2f), Offset(l - 2f, t + 10f), 2.4f)
            drawLine(color, Offset(l + 4f, t + 2f), Offset(l + 10f, t + 10f), 2.4f)
            drawLine(color, Offset(r - 2f, b - 2f), Offset(r - 10f, b - 8f), 2.4f)
            drawLine(color, Offset(r - 2f, b - 2f), Offset(r - 10f, b + 4f), 2.4f)
        }
        ShapeKind.SINE_WAVE -> {
            val p = Path().apply {
                for (i in 0..32) {
                    val f = i / 32f
                    val px = l + w * f
                    val py = cy - sin(f * 2.0 * PI).toFloat() * h * 0.36f
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
            }
            drawPath(p, color, style = stroke)
        }
        ShapeKind.CYLINDER -> {
            if (fill) drawRect(fillColor, Offset(l + 6f, t + 6f), Size(w - 12f, h - 12f))
            drawOval(color, Offset(l + 6f, t), Size(w - 12f, 12f), style = stroke)
            drawLine(color, Offset(l + 6f, t + 6f), Offset(l + 6f, b - 6f), 2.6f)
            drawLine(color, Offset(r - 6f, t + 6f), Offset(r - 6f, b - 6f), 2.6f)
            drawArc(color, 0f, 180f, false, Offset(l + 6f, b - 12f), Size(w - 12f, 12f), style = stroke)
        }
        ShapeKind.CLOUD_CALLOUT -> {
            val p = Path().apply {
                moveTo(l + 8f, t); lineTo(r - 8f, t); lineTo(r, t + 8f)
                lineTo(r, b - 14f); lineTo(r - 8f, b - 8f)
                lineTo(l + w * 0.35f, b - 8f); lineTo(l + w * 0.16f, b)
                lineTo(l + w * 0.20f, b - 8f); lineTo(l + 8f, b - 8f)
                lineTo(l, b - 14f); lineTo(l, t + 8f); close()
            }
            if (fill) drawPath(p, fillColor)
            drawPath(p, color, style = stroke)
        }
    }
}

package com.inknotes.tablet.ui.editor

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.inknotes.tablet.model.AppVisualStyle
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.ScribbleSensitivity
import com.inknotes.tablet.ui.theme.LocalInkPalette
import com.inknotes.tablet.ui.theme.paletteForStyle
import kotlin.math.roundToInt

private val CURATED_STUDY_PALETTES: List<Pair<String, List<Long>>> = listOf(
    "Tinta Clásica" to listOf(0xFF111827, 0xFF334155, 0xFF1B4FD8, 0xFF0F766E, 0xFFDC2626, 0xFF7C3AED),
    "Pastel GoodNotes" to listOf(0xFFFDE68A, 0xFFA7F3D0, 0xFFBAE6FD, 0xFFDDD6FE, 0xFFFBCFE8, 0xFFFED7AA),
    "Neón Samsung" to listOf(0xFFFDE047, 0xFF4ADE80, 0xFF22D3EE, 0xFFA855F7, 0xFFFF6B9D, 0xFFFB923C),
    "Tierra y Bosque" to listOf(0xFF4A3728, 0xFF7C4A2D, 0xFF3D6B59, 0xFF5D6D47, 0xFFB85D43, 0xFF6B7280)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrushStudioDialog(
    tool: PenTool,
    colorArgb: Long,
    width: Float,
    opacity: Float,
    onWidthChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onSaveFavoritePreset: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalInkPalette.current
    val maxRange = if (tool == PenTool.HIGHLIGHTER) 60f else 36f
    val quickSizes = if (tool == PenTool.HIGHLIGHTER) {
        listOf(12f, 20f, 28f, 38f, 52f)
    } else {
        listOf(0.5f, 1.0f, 2.0f, 3.5f, 5.0f, 8.5f, 14f)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = palette.cardBg,
            modifier = Modifier.width(420.dp)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${tool.label} — Estudio", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        "${String.format("%.1f", width)} pt · ${(opacity * 100).roundToInt()}%",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryAccent
                    )
                }

                // Live Stroke Preview Canvas (Samsung Notes style!)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(86.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFFDFBF0))
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(16.dp))
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxWidth().height(54.dp)) {
                        val h = size.height
                        val w = size.width
                        val path = Path().apply {
                            moveTo(0f, h * 0.72f)
                            cubicTo(w * 0.25f, h * 0.05f, w * 0.45f, h * 0.95f, w * 0.72f, h * 0.35f)
                            quadraticTo(w * 0.88f, h * 0.08f, w, h * 0.50f)
                        }
                        val previewColor = Color(colorArgb).copy(
                            alpha = if (tool == PenTool.HIGHLIGHTER) (opacity * 0.55f).coerceIn(0.18f, 0.75f)
                            else opacity.coerceIn(0.18f, 1.0f)
                        )
                        drawPath(
                            path = path,
                            color = previewColor,
                            style = Stroke(
                                width = width.coerceIn(0.5f, 44f),
                                cap = if (tool == PenTool.HIGHLIGHTER || tool == PenTool.CALLIGRAPHY_PEN) StrokeCap.Square else StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }

                Text("Tamaño del trazo", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Slider(
                    value = width.coerceIn(0.5f, maxRange),
                    onValueChange = onWidthChange,
                    valueRange = 0.5f..maxRange
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    quickSizes.forEach { sz ->
                        FilterChip(
                            selected = kotlin.math.abs(width - sz) < 0.22f,
                            onClick = { onWidthChange(sz) },
                            label = { Text("${if (sz % 1f == 0f) sz.toInt() else sz}", fontSize = 12.sp) }
                        )
                    }
                }

                Text("Opacidad", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Slider(
                    value = opacity.coerceIn(0.15f, 1f),
                    onValueChange = onOpacityChange,
                    valueRange = 0.15f..1f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onSaveFavoritePreset) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Guardar favorito", fontSize = 12.sp)
                    }
                    Button(onClick = onDismiss) { Text("Listo") }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomColorCreatorDialog(
    initialColorArgb: Long,
    opacity: Float = 1.0f,
    customColors: List<Long>,
    onOpacityChange: ((Float) -> Unit)? = null,
    onSelectAndAddColor: (Long) -> Unit,
    onRemoveCustomColor: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalInkPalette.current
    val initialHsv = remember(initialColorArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColorArgb.toInt(), it) }
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember { mutableFloatStateOf(initialHsv[1]) }
    var value by remember { mutableFloatStateOf(initialHsv[2]) }
    val previewColorInt = AndroidColor.HSVToColor(floatArrayOf(hue, sat, value))
    val previewArgbLong = (previewColorInt.toLong() and 0x00FFFFFFL) or 0xFF000000L
    var hexText by remember(previewArgbLong) {
        mutableStateOf(String.format("#%06X", (previewArgbLong and 0xFFFFFFL)))
    }

    fun pickFromWheel(pos: Offset, boxSize: Float) {
        val r = (boxSize * 0.5f).coerceAtLeast(1f)
        val dx = pos.x - r
        val dy = pos.y - r
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        val angleDeg = ((Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 360.0) % 360.0).toFloat()
        hue = angleDeg
        sat = (dist / r).coerceIn(0f, 1f)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = palette.cardBg,
            modifier = Modifier.width(500.dp)
        ) {
            Column(
                modifier = Modifier.padding(22.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Rueda Cromática y Paletas", fontWeight = FontWeight.Bold, fontSize = 18.sp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Interactive 2D Circular HSV Color Wheel
                    Box(
                        modifier = Modifier
                            .size(196.dp)
                            .clip(CircleShape)
                            .border(2.dp, palette.borderSubtle, CircleShape)
                            .pointerInput(Unit) {
                                detectTapGestures { offset -> pickFromWheel(offset, size.width.toFloat()) }
                            }
                            .pointerInput(Unit) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    pickFromWheel(change.position, size.width.toFloat())
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = size.minDimension * 0.5f
                            val center = Offset(size.width * 0.5f, size.height * 0.5f)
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
                                    ),
                                    center = center
                                ),
                                radius = r,
                                center = center
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    listOf(Color.White, Color.Transparent),
                                    center = center,
                                    radius = r
                                ),
                                radius = r,
                                center = center
                            )
                            if (value < 0.99f) {
                                drawCircle(
                                    color = Color.Black.copy(alpha = (1f - value).coerceIn(0f, 0.92f)),
                                    radius = r,
                                    center = center
                                )
                            }
                            // Active selection reticle
                            val rad = hue * (PI / 180.0)
                            val rx = center.x + (r * sat * cos(rad)).toFloat()
                            val ry = center.y + (r * sat * sin(rad)).toFloat()
                            drawCircle(Color.White, 10f, Offset(rx, ry), style = Stroke(3f))
                            drawCircle(Color(previewArgbLong), 7f, Offset(rx, ry))
                            drawCircle(Color.Black.copy(alpha = 0.5f), 11f, Offset(rx, ry), style = Stroke(1.2f))
                        }
                    }

                    // Preview, HEX, Brightness & Opacity
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(Color(previewArgbLong))
                                    .border(2.dp, palette.borderSubtle, CircleShape)
                            )
                            OutlinedTextField(
                                value = hexText,
                                onValueChange = { txt ->
                                    hexText = txt
                                    val clean = txt.trim().removePrefix("#")
                                    if (clean.length == 6) {
                                        runCatching {
                                            val parsed = AndroidColor.parseColor("#$clean")
                                            val hsv = FloatArray(3)
                                            AndroidColor.colorToHSV(parsed, hsv)
                                            hue = hsv[0]; sat = hsv[1]; value = hsv[2]
                                        }
                                    }
                                },
                                label = { Text("HEX", fontSize = 11.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Text("Brillo (${(value * 100).roundToInt()}%)", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Slider(value = value, onValueChange = { value = it }, valueRange = 0.05f..1f)

                        if (onOpacityChange != null) {
                            Text("Opacidad (${(opacity * 100).roundToInt()}%)", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Slider(value = opacity.coerceIn(0.15f, 1f), onValueChange = onOpacityChange, valueRange = 0.15f..1f)
                        }

                        Button(
                            onClick = { onSelectAndAddColor(previewArgbLong); onDismiss() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Usar este color", fontSize = 13.sp)
                        }
                    }
                }

                if (customColors.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Mis colores guardados", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        customColors.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(c))
                                    .border(1.5.dp, palette.borderSubtle, CircleShape)
                                    .clickable { onSelectAndAddColor(c); onDismiss() }
                            )
                        }
                    }
                    TextButton(onClick = { customColors.lastOrNull()?.let(onRemoveCustomColor) }) {
                        Text("Quitar último color guardado", fontSize = 11.sp)
                    }
                }

                HorizontalDivider()
                Text("8 Paletas curadas (toca un color)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                STUDIO_COLOR_PALETTES.forEach { (title, colors) ->
                    Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.textSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        colors.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(c))
                                    .border(1.dp, palette.textSecondary.copy(alpha = 0.35f), CircleShape)
                                    .clickable { onSelectAndAddColor(c); onDismiss() }
                            )
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cerrar") }
                }
            }
        }
    }
}

@Composable
fun EraserStudioDialog(
    eraseWholeStroke: Boolean,
    eraserWidth: Float,
    eraseHighlighterOnly: Boolean,
    autoDeselectEraser: Boolean,
    onSelectMode: (wholeStroke: Boolean) -> Unit,
    onWidthChange: (Float) -> Unit,
    onToggleHighlighterOnly: (Boolean) -> Unit,
    onToggleAutoDeselect: (Boolean) -> Unit,
    onClearPageInk: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Borrador Inteligente") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = eraseWholeStroke,
                        onClick = { onSelectMode(true) },
                        label = { Text("Trazo completo") }
                    )
                    FilterChip(
                        selected = !eraseWholeStroke,
                        onClick = { onSelectMode(false) },
                        label = { Text("Por zona") }
                    )
                }
                Text("Tamaño del borrador: ${eraserWidth.roundToInt()} pt", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Slider(value = eraserWidth, onValueChange = onWidthChange, valueRange = 10f..80f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Borrar solo subrayador", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                        Text("Protege tus apuntes de pluma y borra únicamente resaltados.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = eraseHighlighterOnly, onCheckedChange = onToggleHighlighterOnly)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Volver a la herramienta anterior", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                        Text("Regresa automáticamente a tu lápiz o pluma al terminar de borrar.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = autoDeselectEraser, onCheckedChange = onToggleAutoDeselect)
                }
                HorizontalDivider()
                OutlinedButton(
                    onClick = { onClearPageInk(); onDismiss() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Limpiar trazos de esta página")
                }
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Listo") } }
    )
}

@Composable
fun LassoStudioDialog(
    hasLassoRegion: Boolean,
    selectedCount: Int,
    onCaptureSelection: () -> Unit,
    onStartRectangleCapture: () -> Unit,
    onClearSelection: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Selección y Captura (Lazo)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Rodea cualquier zona de tus apuntes o del PDF para mover los elementos seleccionados o tomar una captura al instante.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (hasLassoRegion) {
                    Button(
                        onClick = { onCaptureSelection(); onDismiss() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Tomar captura del área seleccionada")
                    }
                    if (selectedCount > 0) {
                        Text(
                            "$selectedCount elemento(s) seleccionado(s) dentro del lazo.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    TextButton(
                        onClick = { onClearSelection(); onDismiss() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Limpiar selección")
                    }
                }
                OutlinedButton(
                    onClick = { onStartRectangleCapture(); onDismiss() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Recortar rectángulo libre")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } }
    )
}

@Composable
fun SmartWritingAssistDialog(
    stabilizationLevel: Float,
    holdToShapeEnabled: Boolean,
    scribbleToEraseEnabled: Boolean,
    scribbleSensitivity: ScribbleSensitivity,
    autoStraightHighlighter: Boolean,
    shapeFillEnabled: Boolean,
    onStabilizationChange: (Float) -> Unit,
    onToggleHoldToShape: (Boolean) -> Unit,
    onToggleScribbleToErase: (Boolean) -> Unit,
    onSelectScribbleSensitivity: (ScribbleSensitivity) -> Unit,
    onToggleAutoStraightHighlighter: (Boolean) -> Unit,
    onToggleShapeFill: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = LocalInkPalette.current.primaryAccent)
                Spacer(Modifier.width(8.dp))
                Text("Ayuda de trazado y gestos")
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Estabilizador de escritura: ${(stabilizationLevel * 100).roundToInt()}%",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Text(
                    "Suaviza automáticamente el pulso para que tu letra se vea más limpia sobre el cristal.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(value = stabilizationLevel, onValueChange = onStabilizationChange, valueRange = 0f..1f)

                HorizontalDivider()

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Mantener -> Figura perfecta", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                        Text("Dibuja y mantén medio segundo para convertir en línea, flecha, círculo, triángulo o rectángulo.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = holdToShapeEnabled, onCheckedChange = onToggleHoldToShape)
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Tachones para borrar", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                        Text("Haz un garabato rápido en zig-zag (varias pasadas) encima de un trazo para borrarlo.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = scribbleToEraseEnabled, onCheckedChange = onToggleScribbleToErase)
                }

                if (scribbleToEraseEnabled) {
                    Text("Sensibilidad del tachón", fontWeight = FontWeight.Medium, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ScribbleSensitivity.entries.forEach { level ->
                            FilterChip(
                                selected = scribbleSensitivity == level,
                                onClick = { onSelectScribbleSensitivity(level) },
                                label = { Text(level.labelEs, fontSize = 12.sp) }
                            )
                        }
                    }
                    Text(scribbleSensitivity.descriptionEs, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Enderezar subrayador", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                        Text("Alinea automáticamente tus subrayados horizontales o verticales.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = autoStraightHighlighter, onCheckedChange = onToggleAutoStraightHighlighter)
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Fondo suave en rectángulos y figuras", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                        Text("Rellena el interior con baja opacidad del color del borde para resaltar fórmulas y texto.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = shapeFillEnabled, onCheckedChange = onToggleShapeFill)
                }
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Listo") } }
    )
}

@Composable
fun AppStylePickerDialog(
    currentStyle: AppVisualStyle,
    onSelectStyle: (AppVisualStyle) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = LocalInkPalette.current.cardBg,
            modifier = Modifier.width(460.dp)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = LocalInkPalette.current.primaryAccent)
                    Spacer(Modifier.width(8.dp))
                    Text("Estilo visual de InkNotes", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                }
                AppVisualStyle.entries.forEach { style ->
                    val p = paletteForStyle(style)
                    val selected = style == currentStyle
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = p.libraryBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) p.primaryAccent else p.borderSubtle,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { onSelectStyle(style); onDismiss() }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(18.dp).clip(CircleShape).background(p.primaryAccent))
                                    Box(Modifier.size(18.dp).clip(CircleShape).background(p.secondaryAccent))
                                    Box(Modifier.size(18.dp).clip(CircleShape).background(p.floatingIslandBg).border(1.dp, p.borderSubtle, CircleShape))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(style.labelEs, fontWeight = FontWeight.Bold, color = p.textPrimary)
                                    Text(style.subtitleEs, fontSize = 11.sp, color = p.textSecondary)
                                }
                            }
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = "Activo", tint = p.primaryAccent)
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cerrar") }
                }
            }
        }
    }
}

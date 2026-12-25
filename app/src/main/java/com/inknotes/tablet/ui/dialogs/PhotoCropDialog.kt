package com.inknotes.tablet.ui.dialogs

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private enum class CropHandle { NONE, MOVE, TL, TR, BL, BR }

/**
 * Interactive photo crop dialog with live rule-of-thirds overlay, draggable 4 corner handles,
 * interior pan, and aspect ratio presets (Libre, 1:1, 4:3, 16:9).
 */
@Composable
fun PhotoCropDialog(
    bitmap: Bitmap,
    onCropConfirmed: (normLeft: Float, normTop: Float, normRight: Float, normBottom: Float) -> Unit,
    onDismiss: () -> Unit
) {
    val imgBmp = remember(bitmap) { bitmap.asImageBitmap() }
    var left by remember { mutableFloatStateOf(0.05f) }
    var top by remember { mutableFloatStateOf(0.05f) }
    var right by remember { mutableFloatStateOf(0.95f) }
    var bottom by remember { mutableFloatStateOf(0.95f) }
    var activeHandle by remember { mutableStateOf(CropHandle.NONE) }
    var lastDrawRect by remember { mutableStateOf(Triple(0f, 0f, 1f to 1f)) }

    fun applyAspect(targetAspect: Float) {
        val imgAspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
        val cx = (left + right) * 0.5f
        val cy = (top + bottom) * 0.5f
        var nw = 0.85f
        var nh = nw * (imgAspect / targetAspect)
        if (nh > 0.88f) {
            nh = 0.88f
            nw = nh * (targetAspect / imgAspect)
        }
        left = (cx - nw / 2f).coerceIn(0f, 1f - nw)
        top = (cy - nh / 2f).coerceIn(0f, 1f - nh)
        right = (left + nw).coerceIn(0.1f, 1f)
        bottom = (top + nh).coerceIn(0.1f, 1f)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.width(560.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Recortar foto", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Text("Arrastra las esquinas o el interior del recuadro para elegir la zona.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .background(Color(0xFF0F172A), RoundedCornerShape(14.dp))
                        .padding(10.dp)
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(bitmap) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val (ox, oy, wh) = lastDrawRect
                                        val dw = wh.first.coerceAtLeast(1f)
                                        val dh = wh.second.coerceAtLeast(1f)
                                        val cl = ox + left * dw
                                        val ct = oy + top * dh
                                        val cr = ox + right * dw
                                        val cb = oy + bottom * dh
                                        val tol = 40f
                                        activeHandle = when {
                                            hypot((start.x - cl).toDouble(), (start.y - ct).toDouble()) <= tol -> CropHandle.TL
                                            hypot((start.x - cr).toDouble(), (start.y - ct).toDouble()) <= tol -> CropHandle.TR
                                            hypot((start.x - cl).toDouble(), (start.y - cb).toDouble()) <= tol -> CropHandle.BL
                                            hypot((start.x - cr).toDouble(), (start.y - cb).toDouble()) <= tol -> CropHandle.BR
                                            start.x in cl..cr && start.y in ct..cb -> CropHandle.MOVE
                                            else -> CropHandle.NONE
                                        }
                                    },
                                    onDragEnd = { activeHandle = CropHandle.NONE },
                                    onDragCancel = { activeHandle = CropHandle.NONE },
                                    onDrag = { change, drag ->
                                        change.consume()
                                        val (_, _, wh) = lastDrawRect
                                        val dx = drag.x / wh.first.coerceAtLeast(1f)
                                        val dy = drag.y / wh.second.coerceAtLeast(1f)
                                        val minSpan = 0.12f
                                        when (activeHandle) {
                                            CropHandle.TL -> {
                                                left = (left + dx).coerceIn(0f, right - minSpan)
                                                top = (top + dy).coerceIn(0f, bottom - minSpan)
                                            }
                                            CropHandle.TR -> {
                                                right = (right + dx).coerceIn(left + minSpan, 1f)
                                                top = (top + dy).coerceIn(0f, bottom - minSpan)
                                            }
                                            CropHandle.BL -> {
                                                left = (left + dx).coerceIn(0f, right - minSpan)
                                                bottom = (bottom + dy).coerceIn(top + minSpan, 1f)
                                            }
                                            CropHandle.BR -> {
                                                right = (right + dx).coerceIn(left + minSpan, 1f)
                                                bottom = (bottom + dy).coerceIn(top + minSpan, 1f)
                                            }
                                            CropHandle.MOVE -> {
                                                val w = right - left
                                                val h = bottom - top
                                                left = (left + dx).coerceIn(0f, 1f - w)
                                                top = (top + dy).coerceIn(0f, 1f - h)
                                                right = left + w
                                                bottom = top + h
                                            }
                                            CropHandle.NONE -> Unit
                                        }
                                    }
                                )
                            }
                    ) {
                        val scale = min(size.width / bitmap.width, size.height / bitmap.height)
                        val dw = bitmap.width * scale
                        val dh = bitmap.height * scale
                        val ox = (size.width - dw) * 0.5f
                        val oy = (size.height - dh) * 0.5f
                        lastDrawRect = Triple(ox, oy, dw to dh)

                        drawImage(
                            image = imgBmp,
                            dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()),
                            dstSize = IntSize(dw.roundToInt(), dh.roundToInt())
                        )

                        val cl = ox + left * dw
                        val ct = oy + top * dh
                        val cr = ox + right * dw
                        val cb = oy + bottom * dh
                        val shade = Color.Black.copy(alpha = 0.56f)

                        drawRect(shade, Offset(ox, oy), Size(dw, (ct - oy).coerceAtLeast(0f)))
                        drawRect(shade, Offset(ox, cb), Size(dw, (oy + dh - cb).coerceAtLeast(0f)))
                        drawRect(shade, Offset(ox, ct), Size((cl - ox).coerceAtLeast(0f), (cb - ct).coerceAtLeast(0f)))
                        drawRect(shade, Offset(cr, ct), Size((ox + dw - cr).coerceAtLeast(0f), (cb - ct).coerceAtLeast(0f)))

                        drawRect(Color.White, Offset(cl, ct), Size(cr - cl, cb - ct), style = Stroke(2.5f))
                        // Rule-of-thirds guides
                        val cw = cr - cl
                        val ch = cb - ct
                        val gridColor = Color.White.copy(alpha = 0.45f)
                        drawLine(gridColor, Offset(cl + cw / 3f, ct), Offset(cl + cw / 3f, cb), 1f)
                        drawLine(gridColor, Offset(cl + cw * 2f / 3f, ct), Offset(cl + cw * 2f / 3f, cb), 1f)
                        drawLine(gridColor, Offset(cl, ct + ch / 3f), Offset(cr, ct + ch / 3f), 1f)
                        drawLine(gridColor, Offset(cl, ct + ch * 2f / 3f), Offset(cr, ct + ch * 2f / 3f), 1f)

                        listOf(Offset(cl, ct), Offset(cr, ct), Offset(cl, cb), Offset(cr, cb)).forEach { pt ->
                            drawCircle(Color.White, 10f, pt)
                            drawCircle(Color(0xFF2563EB), 6f, pt)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = false, onClick = { left = 0f; top = 0f; right = 1f; bottom = 1f }, label = { Text("Libre / Todo", fontSize = 11.sp) })
                    FilterChip(selected = false, onClick = { applyAspect(1f) }, label = { Text("1:1", fontSize = 11.sp) })
                    FilterChip(selected = false, onClick = { applyAspect(4f / 3f) }, label = { Text("4:3", fontSize = 11.sp) })
                    FilterChip(selected = false, onClick = { applyAspect(16f / 9f) }, label = { Text("16:9", fontSize = 11.sp) })
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancelar") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { left = 0.05f; top = 0.05f; right = 0.95f; bottom = 0.95f }) {
                        Text("Restablecer")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        onCropConfirmed(left, top, right, bottom)
                        onDismiss()
                    }) {
                        Text("Recortar y guardar")
                    }
                }
            }
        }
    }
}

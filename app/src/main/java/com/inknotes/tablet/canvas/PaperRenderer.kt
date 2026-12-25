package com.inknotes.tablet.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.inknotes.tablet.model.InkStroke
import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.PaperTemplate
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.PhotoElement
import com.inknotes.tablet.model.ShapeElement
import com.inknotes.tablet.model.ShapeKind
import com.inknotes.tablet.model.StrokePoint
import com.inknotes.tablet.model.TextBoxElement
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Shared vector renderer used by [InkCanvasView], region capture cropper,
 * and vector PDF export. Supports:
 * - Fountain pen (pressure), Ballpoint (uniform crisp), Calligraphy (35° angled nib),
 *   Brush pen (wide expressive pressure), Pencil (soft graphite), Highlighter (translucent),
 *   per-stroke custom opacity, and Triangle/Line/Rect/Oval/Arrow shapes.
 */
object PaperRenderer {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val shapeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun drawPageBackground(
        canvas: Canvas,
        page: NotePage,
        pdfBaseBitmap: Bitmap? = null,
        drawTemplatesOverPdf: Boolean = false
    ) {
        val pageRect = RectF(0f, 0f, page.width, page.height)
        bgPaint.color = if (pdfBaseBitmap != null) Color.WHITE else page.tone.backgroundHex.toInt()
        bgPaint.alpha = 255
        canvas.drawRect(pageRect, bgPaint)

        if (pdfBaseBitmap != null && !pdfBaseBitmap.isRecycled) {
            val srcRect = Rect(0, 0, pdfBaseBitmap.width, pdfBaseBitmap.height)
            canvas.drawBitmap(pdfBaseBitmap, srcRect, pageRect, imagePaint)
            if (!drawTemplatesOverPdf) return
        }

        drawTemplateLines(canvas, page)
    }

    fun drawTemplateLines(canvas: Canvas, page: NotePage) {
        val w = page.width
        val h = page.height
        val lineColor = page.tone.lineHex.toInt()
        val marginColor = page.tone.marginHex.toInt()

        when (page.template) {
            PaperTemplate.BLANK -> Unit

            PaperTemplate.RULED -> {
                val spacing = 46f
                val topMargin = 110f
                val sidePad = 56f
                linePaint.color = lineColor
                linePaint.strokeWidth = 1.6f
                var y = topMargin
                while (y < h - 48f) {
                    canvas.drawLine(sidePad, y, w - sidePad, y, linePaint)
                    y += spacing
                }
                linePaint.color = marginColor
                linePaint.strokeWidth = 2.0f
                canvas.drawLine(112f, 0f, 112f, h, linePaint)
            }

            PaperTemplate.GRID -> {
                val step = 40f
                linePaint.color = lineColor
                linePaint.strokeWidth = 1.2f
                var x = step
                while (x < w) {
                    canvas.drawLine(x, 0f, x, h, linePaint)
                    x += step
                }
                var y = step
                while (y < h) {
                    canvas.drawLine(0f, y, w, y, linePaint)
                    y += step
                }
            }

            PaperTemplate.DOTTED -> {
                val step = 40f
                bgPaint.color = lineColor
                bgPaint.alpha = 255
                var x = step
                while (x < w - 10f) {
                    var y = step
                    while (y < h - 10f) {
                        canvas.drawCircle(x, y, 2.4f, bgPaint)
                        y += step
                    }
                    x += step
                }
            }

            PaperTemplate.CORNELL -> {
                val headerY = 170f
                val footerY = h - 200f
                val cueX = w * 0.275f
                linePaint.color = marginColor
                linePaint.strokeWidth = 2.5f
                canvas.drawLine(0f, headerY, w, headerY, linePaint)
                canvas.drawLine(0f, footerY, w, footerY, linePaint)
                canvas.drawLine(cueX, headerY, cueX, footerY, linePaint)

                linePaint.color = lineColor
                linePaint.strokeWidth = 1.5f
                var y = headerY + 46f
                while (y < footerY - 12f) {
                    canvas.drawLine(cueX + 20f, y, w - 40f, y, linePaint)
                    y += 46f
                }
                var fy = footerY + 46f
                while (fy < h - 28f) {
                    canvas.drawLine(40f, fy, w - 40f, fy, linePaint)
                    fy += 46f
                }

                val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = marginColor
                    textSize = 18f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                canvas.drawText("IDEAS CLAVE", 40f, headerY + 34f, labelPaint)
                canvas.drawText("NOTAS PRINCIPALES", cueX + 22f, headerY + 34f, labelPaint)
                canvas.drawText("RESUMEN", 40f, footerY + 30f, labelPaint)
            }

            PaperTemplate.PLANNER -> {
                val pad = 48f
                val top = 96f
                val midX = w * 0.52f
                linePaint.color = marginColor
                linePaint.strokeWidth = 2.4f
                canvas.drawLine(pad, top, w - pad, top, linePaint)

                val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = lineColor
                    strokeWidth = 2f
                }
                val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = page.tone.defaultInkHex.toInt()
                    alpha = 185
                    textSize = 20f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                canvas.drawText("AGENDA / HORARIO", pad, top - 16f, titlePaint)
                canvas.drawText("PRIORIDADES & TAREAS", midX + 20f, top - 16f, titlePaint)

                linePaint.color = lineColor
                linePaint.strokeWidth = 1.4f
                var y = top + 58f
                var hour = 8
                val hourPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = page.tone.defaultInkHex.toInt()
                    alpha = 140
                    textSize = 16f
                }
                while (hour <= 20 && y < h - 80f) {
                    canvas.drawText(String.format("%02d:00", hour), pad, y - 6f, hourPaint)
                    canvas.drawLine(pad + 60f, y, midX - 24f, y, linePaint)
                    y += 84f
                    hour++
                }

                val box1 = RectF(midX + 20f, top + 28f, w - pad, top + 430f)
                canvas.drawRoundRect(box1, 16f, 16f, cardPaint)
                var cy = box1.top + 56f
                while (cy < box1.bottom - 20f) {
                    canvas.drawRoundRect(RectF(box1.left + 20f, cy - 18f, box1.left + 40f, cy + 2f), 4f, 4f, cardPaint)
                    canvas.drawLine(box1.left + 56f, cy + 2f, box1.right - 20f, cy + 2f, linePaint)
                    cy += 58f
                }

                val box2 = RectF(midX + 20f, top + 464f, w - pad, h - 60f)
                canvas.drawRoundRect(box2, 16f, 16f, cardPaint)
                canvas.drawText("NOTAS DEL DÍA", box2.left + 18f, box2.top + 36f, titlePaint)
                var ny = box2.top + 78f
                while (ny < box2.bottom - 24f) {
                    canvas.drawLine(box2.left + 18f, ny, box2.right - 18f, ny, linePaint)
                    ny += 44f
                }
            }
        }
    }

    fun drawPageElements(
        canvas: Canvas,
        page: NotePage,
        photoProvider: (PhotoElement) -> Bitmap?,
        selectedIds: Set<String> = emptySet(),
        focusedPhotoId: String? = null
    ) {
        // 1. Photos / captures underneath annotations
        for (photo in page.photos) {
            val bmp = photoProvider(photo)
            val rect = RectF(photo.x, photo.y, photo.x + photo.width, photo.y + photo.height)
            canvas.save()
            if (photo.rotationDeg != 0f) {
                canvas.rotate(photo.rotationDeg, rect.centerX(), rect.centerY())
            }
            if (bmp != null && !bmp.isRecycled) {
                canvas.drawBitmap(bmp, null, rect, imagePaint)
            } else {
                bgPaint.color = Color.argb(40, 100, 116, 139)
                canvas.drawRect(rect, bgPaint)
            }
            val borderColor = when {
                focusedPhotoId == photo.id -> Color.parseColor("#1B4FD8")
                selectedIds.contains(photo.id) -> Color.parseColor("#0EA5E9")
                else -> Color.argb(90, 148, 163, 184)
            }
            shapePaint.color = borderColor
            shapePaint.alpha = Color.alpha(borderColor)
            shapePaint.strokeWidth = if (focusedPhotoId == photo.id || selectedIds.contains(photo.id)) 4.5f else 1.5f
            canvas.drawRect(rect, shapePaint)
            canvas.restore()
        }

        // 2. Highlighter strokes layer (beneath opaque ink so handwriting stays legible)
        for (stroke in page.strokes) {
            if (stroke.isHighlighter || stroke.tool == PenTool.HIGHLIGHTER) {
                drawStroke(canvas, stroke, isSelected = selectedIds.contains(stroke.id))
            }
        }

        // 3. Soft translucent fills for closed shapes underneath handwriting & text so ink pops
        for (shape in page.shapes) {
            drawShapeFill(canvas, shape)
        }

        // 4. Opaque pen / brush / pencil / calligraphy ink layer
        for (stroke in page.strokes) {
            if (!stroke.isHighlighter && stroke.tool != PenTool.HIGHLIGHTER) {
                drawStroke(canvas, stroke, isSelected = selectedIds.contains(stroke.id))
            }
        }

        // 5. Text boxes layer
        for (tb in page.textBoxes) {
            drawTextBox(canvas, tb, isSelected = selectedIds.contains(tb.id))
        }

        // 6. Crisp shape borders rendered on top of strokes & text
        for (shape in page.shapes) {
            drawShapeBorder(canvas, shape, isSelected = selectedIds.contains(shape.id))
        }
    }

    fun drawStroke(
        canvas: Canvas,
        stroke: InkStroke,
        isSelected: Boolean = false
    ) {
        drawPoints(
            canvas = canvas,
            points = stroke.points,
            tool = stroke.tool,
            colorArgb = stroke.colorArgb.toInt(),
            baseWidth = stroke.baseWidth,
            opacity = stroke.opacity,
            isHighlighter = stroke.isHighlighter || stroke.tool == PenTool.HIGHLIGHTER,
            isSelected = isSelected
        )
    }

    fun drawPoints(
        canvas: Canvas,
        points: List<StrokePoint>,
        tool: PenTool,
        colorArgb: Int,
        baseWidth: Float,
        opacity: Float = 1.0f,
        isHighlighter: Boolean,
        isSelected: Boolean = false,
        predictedTip: StrokePoint? = null
    ) {
        if (points.isEmpty()) return

        val effectiveOpacity = when {
            isHighlighter -> (opacity.coerceIn(0.12f, 0.85f) * 255f).toInt().coerceIn(30, 140)
            tool == PenTool.PENCIL -> (opacity.coerceIn(0.15f, 1.0f) * 0.84f * 255f).toInt().coerceIn(30, 220)
            else -> (opacity.coerceIn(0.15f, 1.0f) * 255f).toInt().coerceIn(38, 255)
        }
        val baseColor = Color.argb(
            effectiveOpacity,
            Color.red(colorArgb),
            Color.green(colorArgb),
            Color.blue(colorArgb)
        )

        strokePaint.color = baseColor
        strokePaint.strokeCap = if (isHighlighter || tool == PenTool.CALLIGRAPHY_PEN) Paint.Cap.SQUARE else Paint.Cap.ROUND
        strokePaint.strokeJoin = Paint.Join.ROUND

        if (isSelected) {
            val hlPaint = Paint(strokePaint).apply {
                color = Color.argb(95, 14, 165, 233)
                strokeWidth = baseWidth + 12f
            }
            canvas.drawPath(buildSmoothPath(points, predictedTip), hlPaint)
        }

        val totalCount = if (predictedTip != null) points.size + 1 else points.size
        if (totalCount == 1) {
            val pt = points[0]
            val r = ((baseWidth * widthFactor(tool, pt.pressure, 0f)) / 2f).coerceAtLeast(0.25f)
            bgPaint.color = baseColor
            canvas.drawCircle(pt.x, pt.y, r, bgPaint)
            return
        }

        if (tool == PenTool.BALLPOINT_PEN || isHighlighter) {
            strokePaint.strokeWidth = baseWidth.coerceAtLeast(0.5f)
            canvas.drawPath(buildSmoothPath(points, predictedTip), strokePaint)
            return
        }

        // Variable-pressure / angled-nib quadratic Bézier segments
        val segPath = Path()
        var prevX = points[0].x
        var prevY = points[0].y
        var prevMidX = prevX
        var prevMidY = prevY
        var prevP = points[0].pressure

        for (i in 1 until points.size) {
            val pt = points[i]
            val midX = (prevX + pt.x) * 0.5f
            val midY = (prevY + pt.y) * 0.5f
            val segAngle = atan2((pt.y - prevY).toDouble(), (pt.x - prevX).toDouble()).toFloat()
            segPath.reset()
            segPath.moveTo(prevMidX, prevMidY)
            segPath.quadTo(prevX, prevY, midX, midY)
            val pressureAvg = (prevP + pt.pressure) * 0.5f
            strokePaint.strokeWidth = (baseWidth * widthFactor(tool, pressureAvg, segAngle)).coerceAtLeast(0.35f)
            canvas.drawPath(segPath, strokePaint)

            prevMidX = midX
            prevMidY = midY
            prevX = pt.x
            prevY = pt.y
            prevP = pt.pressure
        }

        val finalPt = predictedTip ?: points.last()
        val tailAngle = atan2((finalPt.y - prevY).toDouble(), (finalPt.x - prevX).toDouble()).toFloat()
        segPath.reset()
        segPath.moveTo(prevMidX, prevMidY)
        segPath.quadTo(prevX, prevY, finalPt.x, finalPt.y)
        strokePaint.strokeWidth = (baseWidth * widthFactor(tool, (prevP + finalPt.pressure) * 0.5f, tailAngle))
            .coerceAtLeast(0.35f)
        canvas.drawPath(segPath, strokePaint)
    }

    private fun widthFactor(tool: PenTool, pressure: Float, segAngleRad: Float): Float {
        val p = pressure.coerceIn(0.15f, 1.0f)
        return when (tool) {
            PenTool.FOUNTAIN_PEN -> 0.54f + p * 0.86f
            PenTool.BRUSH_PEN -> 0.28f + p * 1.50f
            PenTool.CALLIGRAPHY_PEN -> {
                // Classic 35° angled calligraphy nib: thick downstrokes, crisp thin hairlines!
                val nibRad = Math.toRadians(35.0).toFloat()
                val factor = abs(sin((segAngleRad - nibRad).toDouble())).toFloat()
                (0.28f + factor * 1.10f) * (0.78f + p * 0.35f)
            }
            PenTool.PENCIL -> 0.65f + p * 0.42f
            PenTool.BALLPOINT_PEN -> 1.0f
            PenTool.HIGHLIGHTER -> 1.0f
            else -> 1.0f
        }
    }

    fun buildSmoothPath(points: List<StrokePoint>, predictedTip: StrokePoint? = null): Path {
        val path = Path()
        if (points.isEmpty()) return path
        val first = points[0]
        path.moveTo(first.x, first.y)
        var prevX = first.x
        var prevY = first.y
        for (i in 1 until points.size) {
            val pt = points[i]
            val midX = (prevX + pt.x) * 0.5f
            val midY = (prevY + pt.y) * 0.5f
            path.quadTo(prevX, prevY, midX, midY)
            prevX = pt.x
            prevY = pt.y
        }
        val last = predictedTip ?: points.last()
        path.lineTo(last.x, last.y)
        return path
    }

    fun drawShapeFill(canvas: Canvas, shape: ShapeElement) {
        if (!shape.filled || shape.fillAlpha <= 0f) return
        if (shape.kind != ShapeKind.RECTANGLE && shape.kind != ShapeKind.OVAL && shape.kind != ShapeKind.TRIANGLE) return
        val alpha = (shape.fillAlpha.coerceIn(0.04f, 0.35f) * shape.opacity.coerceIn(0.15f, 1.0f) * 255f)
            .toInt().coerceIn(8, 120)
        val c = shape.colorArgb.toInt()
        shapeFillPaint.color = Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
        drawShapeGeom(canvas, shape, shapeFillPaint)
    }

    fun drawShapeBorder(canvas: Canvas, shape: ShapeElement, isSelected: Boolean = false) {
        val isRect = shape.kind == ShapeKind.RECTANGLE
        shapePaint.strokeCap = if (isRect) Paint.Cap.SQUARE else Paint.Cap.ROUND
        shapePaint.strokeJoin = if (isRect) Paint.Join.MITER else Paint.Join.ROUND
        if (isSelected) {
            shapePaint.color = Color.argb(95, 14, 165, 233)
            shapePaint.strokeWidth = shape.strokeWidth + 10f
            drawShapeGeom(canvas, shape, shapePaint)
        }
        val alpha = (shape.opacity.coerceIn(0.15f, 1.0f) * 255f).toInt().coerceIn(38, 255)
        val c = shape.colorArgb.toInt()
        shapePaint.color = Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
        shapePaint.strokeWidth = shape.strokeWidth.coerceAtLeast(0.5f)
        drawShapeGeom(canvas, shape, shapePaint)
        shapePaint.strokeCap = Paint.Cap.ROUND
        shapePaint.strokeJoin = Paint.Join.ROUND
    }

    fun drawShape(canvas: Canvas, shape: ShapeElement, isSelected: Boolean = false) {
        drawShapeFill(canvas, shape)
        drawShapeBorder(canvas, shape, isSelected)
    }

    private fun drawShapeGeom(canvas: Canvas, shape: ShapeElement, paint: Paint) {
        val x1 = shape.startX
        val y1 = shape.startY
        val x2 = shape.endX
        val y2 = shape.endY
        when (shape.kind) {
            ShapeKind.LINE -> canvas.drawLine(x1, y1, x2, y2, paint)
            ShapeKind.RECTANGLE -> canvas.drawRect(
                minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2), paint
            )
            ShapeKind.OVAL -> canvas.drawOval(
                RectF(minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2)), paint
            )
            ShapeKind.TRIANGLE -> {
                val mx = shape.midX ?: ((x1 + x2) * 0.5f)
                val my = shape.midY ?: minOf(y1, y2)
                val p1x = if (shape.midX != null) x1 else minOf(x1, x2)
                val p1y = if (shape.midY != null) y1 else maxOf(y1, y2)
                val p3x = if (shape.midX != null) x2 else maxOf(x1, x2)
                val p3y = if (shape.midY != null) y2 else maxOf(y1, y2)
                val triPath = Path().apply {
                    moveTo(p1x, p1y)
                    lineTo(mx, my)
                    lineTo(p3x, p3y)
                    close()
                }
                canvas.drawPath(triPath, paint)
            }
            ShapeKind.ARROW -> {
                canvas.drawLine(x1, y1, x2, y2, paint)
                val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
                val len = hypot((x2 - x1).toDouble(), (y2 - y1).toDouble()).toFloat()
                val headLen = (paint.strokeWidth * 4.2f).coerceIn(14f, len * 0.45f)
                val spread = Math.toRadians(28.0)
                val ax1 = x2 - (headLen * cos(angle - spread)).toFloat()
                val ay1 = y2 - (headLen * sin(angle - spread)).toFloat()
                val ax2 = x2 - (headLen * cos(angle + spread)).toFloat()
                val ay2 = y2 - (headLen * sin(angle + spread)).toFloat()
                canvas.drawLine(x2, y2, ax1, ay1, paint)
                canvas.drawLine(x2, y2, ax2, ay2, paint)
            }
        }
    }

    fun drawTextBox(canvas: Canvas, tb: TextBoxElement, isSelected: Boolean = false) {
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tb.colorArgb.toInt()
            textSize = tb.fontSizeSp
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val boxWidth = tb.width.toInt().coerceAtLeast(120)
        val layout = StaticLayout.Builder
            .obtain(tb.text, 0, tb.text.length, textPaint, boxWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(6f, 1.15f)
            .build()

        canvas.save()
        canvas.translate(tb.x, tb.y)
        if (tb.isAiSummary) {
            val cardRect = RectF(-14f, -14f, boxWidth + 14f, layout.height + 16f)
            bgPaint.color = Color.argb(235, 240, 245, 255)
            canvas.drawRoundRect(cardRect, 14f, 14f, bgPaint)
            shapePaint.color = Color.parseColor("#6366F1")
            shapePaint.strokeWidth = 2.5f
            canvas.drawRoundRect(cardRect, 14f, 14f, shapePaint)
        }
        if (isSelected) {
            val selRect = RectF(-10f, -10f, boxWidth + 10f, layout.height + 10f)
            shapePaint.color = Color.parseColor("#0EA5E9")
            shapePaint.strokeWidth = 3f
            canvas.drawRoundRect(selRect, 10f, 10f, shapePaint)
        }
        layout.draw(canvas)
        canvas.restore()
    }
}

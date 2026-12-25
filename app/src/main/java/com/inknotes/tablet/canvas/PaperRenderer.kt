package com.inknotes.tablet.canvas

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Shared vector renderer used by [InkCanvasView], region capture cropper,
 * and vector PDF export. Features:
 * - Finite paper sizes AND viewport-tiled infinite whiteboards (*Pizarra sin final*).
 * - Procedural paper-tooth graphite texture shader for realistic [PenTool.PENCIL].
 * - Active photo corner resize handles & top move indicator.
 * - Full library of 24 vector shapes (polygons, arrows, electronics, math axes, waves, callouts).
 */
object PaperRenderer {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val pencilPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val pencilDotPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val shapeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#2563EB")
    }
    private val handleGlyphPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    @Volatile
    private var cachedGraphiteShader: BitmapShader? = null

    /**
     * Generates a seamless 96×96 procedural paper-tooth grain shader so [PenTool.PENCIL]
     * deposits rich graphite on paper peaks and leaves authentic airy specks in valleys.
     */
    private fun getGraphiteShader(): BitmapShader {
        cachedGraphiteShader?.let { return it }
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)

        fun hash2d(gx: Int, gy: Int, seed: Int): Float {
            var h = ((gx and 0xFF) * 374761393) + ((gy and 0xFF) * 668265263) + (seed * 2147483647)
            h = (h xor (h shr 13)) * 1274126177
            h = h xor (h shr 16)
            return (h and 0x7FFFFFFF).toFloat() / Int.MAX_VALUE.toFloat()
        }

        fun tileValueNoise(x: Int, y: Int, cell: Int, seed: Int): Float {
            val cells = size / cell
            val fx = (x % size).toFloat() / cell
            val fy = (y % size).toFloat() / cell
            val x0 = floor(fx.toDouble()).toInt() % cells
            val y0 = floor(fy.toDouble()).toInt() % cells
            val x1 = (x0 + 1) % cells
            val y1 = (y0 + 1) % cells
            val tx = fx - floor(fx.toDouble()).toFloat()
            val ty = fy - floor(fy.toDouble()).toFloat()
            val v00 = hash2d(x0, y0, seed)
            val v10 = hash2d(x1, y0, seed)
            val v01 = hash2d(x0, y1, seed)
            val v11 = hash2d(x1, y1, seed)
            val top = v00 + (v10 - v00) * tx
            val bot = v01 + (v11 - v01) * tx
            return top + (bot - top) * ty
        }

        for (y in 0 until size) {
            for (x in 0 until size) {
                val fibers = tileValueNoise(x, y, 4, 17)
                val medium = tileValueNoise(x, y, 2, 53)
                val speckle = hash2d(x, y, 97)
                val grain = fibers * 0.55f + medium * 0.25f + speckle * 0.20f
                val alpha = if (grain < 0.36f) {
                    (12f + (grain / 0.36f) * 58f).toInt()
                } else {
                    (155f + ((grain - 0.36f) / 0.64f) * 95f).toInt()
                }.coerceIn(12, 250)
                pixels[y * size + x] = Color.argb(alpha, 255, 255, 255)
            }
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        return BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).also {
            cachedGraphiteShader = it
        }
    }

    fun drawPageBackground(
        canvas: Canvas,
        page: NotePage,
        pdfBaseBitmap: Bitmap? = null,
        drawTemplatesOverPdf: Boolean = false,
        visibleWorldRect: RectF? = null
    ) {
        val isInfinite = page.isInfiniteBoard || page.paperSize.isInfinite
        if (isInfinite) {
            val bounds = visibleWorldRect?.let {
                RectF(it.left - 160f, it.top - 160f, it.right + 160f, it.bottom + 160f)
            } ?: RectF(0f, 0f, page.width, page.height)
            bgPaint.color = page.tone.backgroundHex.toInt()
            bgPaint.alpha = 255
            canvas.drawRect(bounds, bgPaint)
            drawTemplateLines(canvas, page, bounds)
            return
        }

        val pageRect = RectF(0f, 0f, page.width, page.height)
        bgPaint.color = if (pdfBaseBitmap != null) Color.WHITE else page.tone.backgroundHex.toInt()
        bgPaint.alpha = 255
        canvas.drawRect(pageRect, bgPaint)

        if (pdfBaseBitmap != null && !pdfBaseBitmap.isRecycled) {
            val srcRect = Rect(0, 0, pdfBaseBitmap.width, pdfBaseBitmap.height)
            canvas.drawBitmap(pdfBaseBitmap, srcRect, pageRect, imagePaint)
            if (!drawTemplatesOverPdf) return
        }

        drawTemplateLines(canvas, page, null)
    }

    fun drawTemplateLines(canvas: Canvas, page: NotePage, visibleWorldRect: RectF? = null) {
        val isInfinite = page.isInfiniteBoard || page.paperSize.isInfinite
        val lineColor = page.tone.lineHex.toInt()
        val marginColor = page.tone.marginHex.toInt()

        if (isInfinite && visibleWorldRect != null) {
            val b = visibleWorldRect
            when (page.template) {
                PaperTemplate.BLANK -> Unit
                PaperTemplate.RULED -> {
                    var step = 46f
                    while ((b.height() / step) > 220f) step *= 2f
                    linePaint.color = lineColor
                    linePaint.strokeWidth = 1.6f
                    var y = floor(b.top / step) * step
                    while (y <= b.bottom) {
                        canvas.drawLine(b.left, y, b.right, y, linePaint)
                        y += step
                    }
                }
                PaperTemplate.GRID, PaperTemplate.CORNELL, PaperTemplate.PLANNER -> {
                    var step = 40f
                    while ((b.width() / step) > 220f || (b.height() / step) > 220f) step *= 2f
                    linePaint.color = lineColor
                    linePaint.strokeWidth = 1.2f
                    var x = floor(b.left / step) * step
                    while (x <= b.right) {
                        canvas.drawLine(x, b.top, x, b.bottom, linePaint)
                        x += step
                    }
                    var y = floor(b.top / step) * step
                    while (y <= b.bottom) {
                        canvas.drawLine(b.left, y, b.right, y, linePaint)
                        y += step
                    }
                    if (page.template == PaperTemplate.CORNELL || page.template == PaperTemplate.PLANNER) {
                        canvas.save()
                        drawFiniteTemplate(canvas, page.width, page.height, page.template, lineColor, marginColor, page.tone.defaultInkHex.toInt())
                        canvas.restore()
                    }
                }
                PaperTemplate.DOTTED -> {
                    var step = 40f
                    while ((b.width() / step) > 160f || (b.height() / step) > 160f) step *= 2f
                    bgPaint.color = lineColor
                    bgPaint.alpha = 255
                    var x = floor(b.left / step) * step
                    while (x <= b.right) {
                        var y = floor(b.top / step) * step
                        while (y <= b.bottom) {
                            canvas.drawCircle(x, y, 2.3f, bgPaint)
                            y += step
                        }
                        x += step
                    }
                }
            }
            return
        }

        drawFiniteTemplate(canvas, page.width, page.height, page.template, lineColor, marginColor, page.tone.defaultInkHex.toInt())
    }

    private fun drawFiniteTemplate(
        canvas: Canvas,
        w: Float,
        h: Float,
        template: PaperTemplate,
        lineColor: Int,
        marginColor: Int,
        defaultInkColor: Int
    ) {
        when (template) {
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
                    color = defaultInkColor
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
                    color = defaultInkColor
                    alpha = 140
                    textSize = 16f
                }
                while (hour <= 20 && y < h - 80f) {
                    canvas.drawText(String.format("%02d:00", hour), pad, y - 6f, hourPaint)
                    canvas.drawLine(pad + 60f, y, midX - 24f, y, linePaint)
                    y += 84f
                    hour++
                }

                val box1 = RectF(midX + 20f, top + 28f, w - pad, (top + 430f).coerceAtMost(h - 140f))
                canvas.drawRoundRect(box1, 16f, 16f, cardPaint)
                var cy = box1.top + 56f
                while (cy < box1.bottom - 20f) {
                    canvas.drawRoundRect(RectF(box1.left + 20f, cy - 18f, box1.left + 40f, cy + 2f), 4f, 4f, cardPaint)
                    canvas.drawLine(box1.left + 56f, cy + 2f, box1.right - 20f, cy + 2f, linePaint)
                    cy += 58f
                }

                if (box1.bottom + 80f < h - 60f) {
                    val box2 = RectF(midX + 20f, box1.bottom + 34f, w - pad, h - 60f)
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
    }

    fun drawPageElements(
        canvas: Canvas,
        page: NotePage,
        photoProvider: (PhotoElement) -> Bitmap?,
        selectedIds: Set<String> = emptySet(),
        focusedPhotoId: String? = null,
        activePhotoId: String? = null,
        currentScale: Float = 1f
    ) {
        // 1. Photos / captures underneath annotations
        for (photo in page.photos) {
            val bmp = photoProvider(photo)
            val rect = RectF(photo.x, photo.y, photo.x + photo.width, photo.y + photo.height)
            val isActivePhoto = activePhotoId == photo.id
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
                isActivePhoto -> Color.parseColor("#2563EB")
                focusedPhotoId == photo.id -> Color.parseColor("#1B4FD8")
                selectedIds.contains(photo.id) -> Color.parseColor("#0EA5E9")
                else -> Color.argb(90, 148, 163, 184)
            }
            shapePaint.color = borderColor
            shapePaint.alpha = Color.alpha(borderColor)
            shapePaint.strokeWidth = when {
                isActivePhoto -> 3.5f / currentScale.coerceAtLeast(0.5f)
                focusedPhotoId == photo.id || selectedIds.contains(photo.id) -> 4.5f
                else -> 1.5f
            }
            canvas.drawRect(rect, shapePaint)
            canvas.restore()

            if (isActivePhoto) {
                drawPhotoHandles(canvas, rect, currentScale)
            }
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

    private fun drawPhotoHandles(canvas: Canvas, rect: RectF, currentScale: Float) {
        val inv = 1f / currentScale.coerceAtLeast(0.5f)
        val r = 10f * inv
        handleStrokePaint.strokeWidth = 2.8f * inv
        val corners = listOf(
            rect.left to rect.top,
            rect.right to rect.top,
            rect.left to rect.bottom,
            rect.right to rect.bottom
        )
        for ((cx, cy) in corners) {
            canvas.drawCircle(cx, cy, r, handleFillPaint)
            canvas.drawCircle(cx, cy, r, handleStrokePaint)
        }
        // Top-center move grab pill ("✥")
        val pillW = 46f * inv
        val pillH = 22f * inv
        val pillCx = rect.centerX()
        val pillCy = rect.top - 18f * inv
        val pillRect = RectF(pillCx - pillW / 2f, pillCy - pillH / 2f, pillCx + pillW / 2f, pillCy + pillH / 2f)
        bgPaint.color = Color.parseColor("#2563EB")
        bgPaint.alpha = 240
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, bgPaint)
        handleGlyphPaint.textSize = 14f * inv
        canvas.drawText("✥", pillCx, pillCy + 5f * inv, handleGlyphPaint)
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
            tool == PenTool.PENCIL -> (opacity.coerceIn(0.15f, 1.0f) * 0.90f * 255f).toInt().coerceIn(35, 232)
            else -> (opacity.coerceIn(0.15f, 1.0f) * 255f).toInt().coerceIn(38, 255)
        }
        val rCol = Color.red(colorArgb)
        val gCol = Color.green(colorArgb)
        val bCol = Color.blue(colorArgb)
        val baseColor = Color.argb(effectiveOpacity, rCol, gCol, bCol)

        if (isSelected) {
            val hlPaint = Paint(strokePaint).apply {
                color = Color.argb(95, 14, 165, 233)
                strokeWidth = baseWidth + 12f
            }
            canvas.drawPath(buildSmoothPath(points, predictedTip), hlPaint)
        }

        // Authentic textured graphite pencil rendering (procedural paper-tooth grain + dry dust halo)
        if (tool == PenTool.PENCIL) {
            val shader = getGraphiteShader()
            pencilPaint.shader = shader
            pencilDotPaint.shader = shader

            val totalCount = if (predictedTip != null) points.size + 1 else points.size
            if (totalCount == 1) {
                val pt = points[0]
                val rad = ((baseWidth * (0.68f + pt.pressure * 0.48f)) / 2f).coerceAtLeast(0.3f)
                pencilDotPaint.colorFilter = PorterDuffColorFilter(baseColor, PorterDuff.Mode.SRC_IN)
                canvas.drawCircle(pt.x, pt.y, rad, pencilDotPaint)
                return
            }

            val haloColor = Color.argb((effectiveOpacity * 0.34f).toInt().coerceIn(14, 95), rCol, gCol, bCol)
            val haloFilter = PorterDuffColorFilter(haloColor, PorterDuff.Mode.SRC_IN)
            val segPath = Path()
            var prevX = points[0].x
            var prevY = points[0].y
            var prevMidX = prevX
            var prevMidY = prevY
            var prevP = points[0].pressure
            var prevT = points[0].tilt

            fun drawPencilSeg(x1: Float, y1: Float, mx: Float, my: Float, pressureAvg: Float, tiltAvg: Float) {
                segPath.reset()
                segPath.moveTo(prevMidX, prevMidY)
                segPath.quadTo(x1, y1, mx, my)
                val w = (baseWidth * (0.68f + pressureAvg.coerceIn(0.15f, 1f) * 0.48f) * (1f + tiltAvg.coerceIn(0f, 1f) * 0.55f))
                    .coerceAtLeast(0.45f)
                // Pass 1: subtle dry-graphite edge dust
                pencilPaint.colorFilter = haloFilter
                pencilPaint.strokeWidth = w * 1.34f
                canvas.drawPath(segPath, pencilPaint)
                // Pass 2: textured graphite core weighted by stylus pressure
                val coreAlpha = (effectiveOpacity * (0.55f + pressureAvg.coerceIn(0.15f, 1f) * 0.45f))
                    .toInt().coerceIn(35, 250)
                pencilPaint.colorFilter = PorterDuffColorFilter(Color.argb(coreAlpha, rCol, gCol, bCol), PorterDuff.Mode.SRC_IN)
                pencilPaint.strokeWidth = w
                canvas.drawPath(segPath, pencilPaint)
            }

            for (i in 1 until points.size) {
                val pt = points[i]
                val midX = (prevX + pt.x) * 0.5f
                val midY = (prevY + pt.y) * 0.5f
                drawPencilSeg(prevX, prevY, midX, midY, (prevP + pt.pressure) * 0.5f, (prevT + pt.tilt) * 0.5f)
                prevMidX = midX
                prevMidY = midY
                prevX = pt.x
                prevY = pt.y
                prevP = pt.pressure
                prevT = pt.tilt
            }
            val finalPt = predictedTip ?: points.last()
            drawPencilSeg(prevX, prevY, finalPt.x, finalPt.y, (prevP + finalPt.pressure) * 0.5f, (prevT + finalPt.tilt) * 0.5f)
            return
        }

        strokePaint.color = baseColor
        strokePaint.strokeCap = if (isHighlighter || tool == PenTool.CALLIGRAPHY_PEN) Paint.Cap.SQUARE else Paint.Cap.ROUND
        strokePaint.strokeJoin = Paint.Join.ROUND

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
                val nibRad = Math.toRadians(35.0).toFloat()
                val factor = abs(sin((segAngleRad - nibRad).toDouble())).toFloat()
                (0.28f + factor * 1.10f) * (0.78f + p * 0.35f)
            }
            PenTool.PENCIL -> 0.68f + p * 0.48f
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
        if (!shape.kind.isClosedFillable) return
        val alpha = (shape.fillAlpha.coerceIn(0.04f, 0.42f) * shape.opacity.coerceIn(0.15f, 1.0f) * 255f)
            .toInt().coerceIn(8, 130)
        val c = shape.colorArgb.toInt()
        shapeFillPaint.color = Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
        drawShapeGeom(canvas, shape, shapeFillPaint, isFillPass = true)
    }

    fun drawShapeBorder(canvas: Canvas, shape: ShapeElement, isSelected: Boolean = false) {
        val crispCorners = shape.kind == ShapeKind.RECTANGLE ||
            shape.kind == ShapeKind.RIGHT_TRIANGLE ||
            shape.kind == ShapeKind.DIAMOND ||
            shape.kind == ShapeKind.BLOCK_ARROW ||
            shape.kind == ShapeKind.RESISTOR ||
            shape.kind == ShapeKind.STAR
        shapePaint.strokeCap = if (crispCorners) Paint.Cap.SQUARE else Paint.Cap.ROUND
        shapePaint.strokeJoin = if (crispCorners) Paint.Join.MITER else Paint.Join.ROUND
        if (isSelected) {
            shapePaint.color = Color.argb(95, 14, 165, 233)
            shapePaint.strokeWidth = shape.strokeWidth + 10f
            drawShapeGeom(canvas, shape, shapePaint, isFillPass = false)
        }
        val alpha = (shape.opacity.coerceIn(0.15f, 1.0f) * 255f).toInt().coerceIn(38, 255)
        val c = shape.colorArgb.toInt()
        shapePaint.color = Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
        shapePaint.strokeWidth = shape.strokeWidth.coerceAtLeast(0.5f)
        drawShapeGeom(canvas, shape, shapePaint, isFillPass = false)
        shapePaint.strokeCap = Paint.Cap.ROUND
        shapePaint.strokeJoin = Paint.Join.ROUND
    }

    fun drawShape(canvas: Canvas, shape: ShapeElement, isSelected: Boolean = false) {
        drawShapeFill(canvas, shape)
        drawShapeBorder(canvas, shape, isSelected)
    }

    private fun drawArrowHead(canvas: Canvas, tipX: Float, tipY: Float, angleRad: Double, paint: Paint, len: Float) {
        val headLen = (paint.strokeWidth * 4.2f).coerceIn(12f, len * 0.42f)
        val spread = Math.toRadians(28.0)
        canvas.drawLine(
            tipX, tipY,
            tipX - (headLen * cos(angleRad - spread)).toFloat(),
            tipY - (headLen * sin(angleRad - spread)).toFloat(),
            paint
        )
        canvas.drawLine(
            tipX, tipY,
            tipX - (headLen * cos(angleRad + spread)).toFloat(),
            tipY - (headLen * sin(angleRad + spread)).toFloat(),
            paint
        )
    }

    private fun buildRegularPolygon(minX: Float, minY: Float, maxX: Float, maxY: Float, sides: Int): Path {
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val rx = (maxX - minX) * 0.5f
        val ry = (maxY - minY) * 0.5f
        val path = Path()
        for (i in 0 until sides) {
            val a = -PI / 2.0 + (2.0 * PI * i) / sides
            val px = cx + (rx * cos(a)).toFloat()
            val py = cy + (ry * sin(a)).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        return path
    }

    private fun drawShapeGeom(canvas: Canvas, shape: ShapeElement, paint: Paint, isFillPass: Boolean) {
        val x1 = shape.startX
        val y1 = shape.startY
        val x2 = shape.endX
        val y2 = shape.endY
        val minX = minOf(x1, x2)
        val maxX = maxOf(x1, x2)
        val minY = minOf(y1, y2)
        val maxY = maxOf(y1, y2)
        val w = (maxX - minX).coerceAtLeast(1f)
        val h = (maxY - minY).coerceAtLeast(1f)
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val dx = x2 - x1
        val dy = y2 - y1
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
        val ux = dx / len
        val uy = dy / len
        val nx = -uy
        val ny = ux

        when (shape.kind) {
            ShapeKind.LINE -> if (!isFillPass) canvas.drawLine(x1, y1, x2, y2, paint)

            ShapeKind.RECTANGLE -> canvas.drawRect(minX, minY, maxX, maxY, paint)

            ShapeKind.ROUNDED_RECT -> {
                val r = min(w, h) * 0.18f
                canvas.drawRoundRect(RectF(minX, minY, maxX, maxY), r, r, paint)
            }

            ShapeKind.OVAL -> canvas.drawOval(RectF(minX, minY, maxX, maxY), paint)

            ShapeKind.TRIANGLE -> {
                val mx = shape.midX ?: cx
                val my = shape.midY ?: minY
                val p1x = if (shape.midX != null) x1 else minX
                val p1y = if (shape.midY != null) y1 else maxY
                val p3x = if (shape.midX != null) x2 else maxX
                val p3y = if (shape.midY != null) y2 else maxY
                val triPath = Path().apply {
                    moveTo(p1x, p1y); lineTo(mx, my); lineTo(p3x, p3y); close()
                }
                canvas.drawPath(triPath, paint)
            }

            ShapeKind.RIGHT_TRIANGLE -> {
                val p = Path().apply {
                    moveTo(minX, minY); lineTo(minX, maxY); lineTo(maxX, maxY); close()
                }
                canvas.drawPath(p, paint)
            }

            ShapeKind.DIAMOND -> {
                val p = Path().apply {
                    moveTo(cx, minY); lineTo(maxX, cy); lineTo(cx, maxY); lineTo(minX, cy); close()
                }
                canvas.drawPath(p, paint)
            }

            ShapeKind.PARALLELOGRAM -> {
                val skew = w * 0.22f
                val p = Path().apply {
                    moveTo(minX + skew, minY); lineTo(maxX, minY)
                    lineTo(maxX - skew, maxY); lineTo(minX, maxY); close()
                }
                canvas.drawPath(p, paint)
            }

            ShapeKind.PENTAGON -> canvas.drawPath(buildRegularPolygon(minX, minY, maxX, maxY, 5), paint)

            ShapeKind.HEXAGON -> canvas.drawPath(buildRegularPolygon(minX, minY, maxX, maxY, 6), paint)

            ShapeKind.STAR -> {
                val rx = w * 0.5f
                val ry = h * 0.5f
                val p = Path()
                for (i in 0 until 10) {
                    val a = -PI / 2.0 + (PI * i) / 5.0
                    val scaleR = if (i % 2 == 0) 1.0 else 0.40
                    val px = cx + (rx * scaleR * cos(a)).toFloat()
                    val py = cy + (ry * scaleR * sin(a)).toFloat()
                    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                }
                p.close()
                canvas.drawPath(p, paint)
            }

            ShapeKind.ARROW -> if (!isFillPass) {
                canvas.drawLine(x1, y1, x2, y2, paint)
                drawArrowHead(canvas, x2, y2, atan2(dy.toDouble(), dx.toDouble()), paint, len)
            }

            ShapeKind.DOUBLE_ARROW -> if (!isFillPass) {
                canvas.drawLine(x1, y1, x2, y2, paint)
                val angle = atan2(dy.toDouble(), dx.toDouble())
                drawArrowHead(canvas, x2, y2, angle, paint, len)
                drawArrowHead(canvas, x1, y1, angle + PI, paint, len)
            }

            ShapeKind.BLOCK_ARROW -> {
                val hw = (len * 0.22f).coerceIn(14f, 65f)
                val shw = hw * 0.48f
                val hl = (len * 0.36f).coerceIn(16f, len * 0.55f)
                val neckX = x2 - ux * hl
                val neckY = y2 - uy * hl
                val p = Path().apply {
                    moveTo(x1 + nx * shw, y1 + ny * shw)
                    lineTo(neckX + nx * shw, neckY + ny * shw)
                    lineTo(neckX + nx * hw, neckY + ny * hw)
                    lineTo(x2, y2)
                    lineTo(neckX - nx * hw, neckY - ny * hw)
                    lineTo(neckX - nx * shw, neckY - ny * shw)
                    lineTo(x1 - nx * shw, y1 - ny * shw)
                    close()
                }
                canvas.drawPath(p, paint)
            }

            ShapeKind.RESISTOR -> if (!isFillPass) {
                val lead = len * 0.18f
                val body = len * 0.64f
                val amp = (len * 0.13f).coerceIn(10f, 34f)
                val p = Path()
                p.moveTo(x1, y1)
                p.lineTo(x1 + ux * lead, y1 + uy * lead)
                val peaks = 6
                for (i in 0 until peaks) {
                    val t = lead + body * ((i + 0.5f) / peaks)
                    val sign = if (i % 2 == 0) 1f else -1f
                    p.lineTo(x1 + ux * t + nx * amp * sign, y1 + uy * t + ny * amp * sign)
                }
                p.lineTo(x1 + ux * (lead + body), y1 + uy * (lead + body))
                p.lineTo(x2, y2)
                canvas.drawPath(p, paint)
            }

            ShapeKind.CAPACITOR -> if (!isFillPass) {
                val plateHalf = (len * 0.22f).coerceIn(14f, 44f)
                val g1 = len * 0.45f
                val g2 = len * 0.55f
                val p1x = x1 + ux * g1
                val p1y = y1 + uy * g1
                val p2x = x1 + ux * g2
                val p2y = y1 + uy * g2
                canvas.drawLine(x1, y1, p1x, p1y, paint)
                canvas.drawLine(p1x + nx * plateHalf, p1y + ny * plateHalf, p1x - nx * plateHalf, p1y - ny * plateHalf, paint)
                canvas.drawLine(p2x + nx * plateHalf, p2y + ny * plateHalf, p2x - nx * plateHalf, p2y - ny * plateHalf, paint)
                canvas.drawLine(p2x, p2y, x2, y2, paint)
            }

            ShapeKind.INDUCTOR -> if (!isFillPass) {
                val lead = len * 0.16f
                val body = len * 0.68f
                val humps = 4
                val step = body / humps
                val bumpH = (len * 0.20f).coerceIn(12f, 42f)
                val p = Path()
                p.moveTo(x1, y1)
                var cur = lead
                p.lineTo(x1 + ux * cur, y1 + uy * cur)
                repeat(humps) {
                    val endT = cur + step
                    val c1t = cur + step * 0.2f
                    val c2t = cur + step * 0.8f
                    p.cubicTo(
                        x1 + ux * c1t + nx * bumpH, y1 + uy * c1t + ny * bumpH,
                        x1 + ux * c2t + nx * bumpH, y1 + uy * c2t + ny * bumpH,
                        x1 + ux * endT, y1 + uy * endT
                    )
                    cur = endT
                }
                p.lineTo(x2, y2)
                canvas.drawPath(p, paint)
            }

            ShapeKind.DIODE -> {
                val triStart = len * 0.28f
                val triEnd = len * 0.72f
                val triHalf = (len * 0.18f).coerceIn(12f, 38f)
                val ax = x1 + ux * triStart
                val ay = y1 + uy * triStart
                val bx = x1 + ux * triEnd
                val by = y1 + uy * triEnd
                val tri = Path().apply {
                    moveTo(ax + nx * triHalf, ay + ny * triHalf)
                    lineTo(bx, by)
                    lineTo(ax - nx * triHalf, ay - ny * triHalf)
                    close()
                }
                canvas.drawPath(tri, paint)
                if (!isFillPass) {
                    canvas.drawLine(x1, y1, ax, ay, paint)
                    canvas.drawLine(bx, by, x2, y2, paint)
                    canvas.drawLine(
                        bx + nx * triHalf, by + ny * triHalf,
                        bx - nx * triHalf, by - ny * triHalf,
                        paint
                    )
                }
            }

            ShapeKind.VOLTAGE_SOURCE -> {
                val midX = (x1 + x2) * 0.5f
                val midY = (y1 + y2) * 0.5f
                val r = (len * 0.24f).coerceIn(16f, 48f)
                canvas.drawCircle(midX, midY, r, paint)
                if (!isFillPass) {
                    canvas.drawLine(x1, y1, midX - ux * r, midY - uy * r, paint)
                    canvas.drawLine(midX + ux * r, midY + uy * r, x2, y2, paint)
                    val sym = r * 0.28f
                    val plusX = midX + ux * (r * 0.44f)
                    val plusY = midY + uy * (r * 0.44f)
                    val minusX = midX - ux * (r * 0.44f)
                    val minusY = midY - uy * (r * 0.44f)
                    canvas.drawLine(plusX - ux * sym, plusY - uy * sym, plusX + ux * sym, plusY + uy * sym, paint)
                    canvas.drawLine(plusX - nx * sym, plusY - ny * sym, plusX + nx * sym, plusY + ny * sym, paint)
                    canvas.drawLine(minusX - nx * sym, minusY - ny * sym, minusX + nx * sym, minusY + ny * sym, paint)
                }
            }

            ShapeKind.GROUND -> if (!isFillPass) {
                val stemEnd = len * 0.56f
                val baseHalf = (len * 0.30f).coerceIn(18f, 52f)
                val sx = x1 + ux * stemEnd
                val sy = y1 + uy * stemEnd
                canvas.drawLine(x1, y1, sx, sy, paint)
                val gap = (len * 0.14f).coerceIn(8f, 20f)
                listOf(1.0f, 0.64f, 0.32f).forEachIndexed { idx, factor ->
                    val bx = sx + ux * (idx * gap)
                    val by = sy + uy * (idx * gap)
                    val hw = baseHalf * factor
                    canvas.drawLine(bx + nx * hw, by + ny * hw, bx - nx * hw, by - ny * hw, paint)
                }
            }

            ShapeKind.AXES_2D -> if (!isFillPass) {
                val axisLen = hypot(w.toDouble(), h.toDouble()).toFloat()
                // Y-axis pointing upward
                canvas.drawLine(minX, maxY, minX, minY, paint)
                drawArrowHead(canvas, minX, minY, -PI / 2.0, paint, axisLen)
                // X-axis pointing right
                canvas.drawLine(minX, maxY, maxX, maxY, paint)
                drawArrowHead(canvas, maxX, maxY, 0.0, paint, axisLen)
            }

            ShapeKind.SINE_WAVE -> if (!isFillPass) {
                val amp = (len * 0.18f).coerceIn(12f, 48f)
                val p = Path()
                val steps = 48
                for (i in 0..steps) {
                    val f = i.toFloat() / steps
                    val t = f * len
                    val offset = sin(f * 2.0 * PI).toFloat() * amp
                    val px = x1 + ux * t + nx * offset
                    val py = y1 + uy * t + ny * offset
                    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                }
                canvas.drawPath(p, paint)
            }

            ShapeKind.CYLINDER -> {
                val capH = (h * 0.22f).coerceIn(12f, 44f)
                val body = Path().apply {
                    addRect(minX, minY + capH * 0.5f, maxX, maxY - capH * 0.5f, Path.Direction.CW)
                }
                val topOval = RectF(minX, minY, maxX, minY + capH)
                val botOval = RectF(minX, maxY - capH, maxX, maxY)
                if (isFillPass) {
                    canvas.drawPath(body, paint)
                    canvas.drawOval(topOval, paint)
                    canvas.drawOval(botOval, paint)
                } else {
                    canvas.drawOval(topOval, paint)
                    canvas.drawLine(minX, minY + capH * 0.5f, minX, maxY - capH * 0.5f, paint)
                    canvas.drawLine(maxX, minY + capH * 0.5f, maxX, maxY - capH * 0.5f, paint)
                    canvas.drawArc(botOval, 0f, 180f, false, paint)
                }
            }

            ShapeKind.CLOUD_CALLOUT -> {
                val tailH = h * 0.20f
                val bubbleBottom = maxY - tailH
                val r = min(w, h - tailH) * 0.22f
                val p = Path().apply {
                    moveTo(minX + r, minY)
                    lineTo(maxX - r, minY)
                    quadTo(maxX, minY, maxX, minY + r)
                    lineTo(maxX, bubbleBottom - r)
                    quadTo(maxX, bubbleBottom, maxX - r, bubbleBottom)
                    lineTo(minX + w * 0.34f, bubbleBottom)
                    lineTo(minX + w * 0.14f, maxY)
                    lineTo(minX + w * 0.20f, bubbleBottom)
                    lineTo(minX + r, bubbleBottom)
                    quadTo(minX, bubbleBottom, minX, bubbleBottom - r)
                    lineTo(minX, minY + r)
                    quadTo(minX, minY, minX + r, minY)
                    close()
                }
                canvas.drawPath(p, paint)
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

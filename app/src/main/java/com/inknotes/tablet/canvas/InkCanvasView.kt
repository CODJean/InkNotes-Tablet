package com.inknotes.tablet.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.input.motionprediction.MotionEventPredictor
import com.inknotes.tablet.model.InkStroke
import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.PhotoElement
import com.inknotes.tablet.model.ShapeElement
import com.inknotes.tablet.model.ShapeKind
import com.inknotes.tablet.model.StrokePoint
import com.inknotes.tablet.model.TextBoxElement
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Ultra-fluid hardware-accelerated tablet handwriting view:
 * - Unbuffered stylus dispatch (`requestUnbufferedDispatch`) for lowest digitizer latency.
 * - `androidx.input:input-motionprediction` (`MotionEventPredictor`) tip prediction.
 * - Historical batched points (`event.historySize`) + quadratic Bézier smoothing.
 * - Dual-layer viewport-sized offscreen dry-ink cache (zero giant-bitmap OOM even at 950% zoom!).
 * - Strict **950% maximum writing zoom**, calibrated either to the full page or to a focused photo.
 * - Clean handwriting ON/OFF toggle + optional "Solo Stylus (Rechazo de Palma)" mode.
 * - Integrated Lasso selection, Shapes preview, Eraser (stroke or zone), Laser trail, Photo tap/drag/focus,
 *   and interactive Region Capture crop overlay.
 */
class InkCanvasView(context: Context) : View(context) {

    interface Listener {
        fun onPageMutated(updatedPage: NotePage, pushUndo: Boolean)
        fun onZoomPercentChanged(displayPercent: Int, isPhotoFocused: Boolean)
        fun onRequestTextBoxAt(pageX: Float, pageY: Float, existing: TextBoxElement?)
        fun onPhotoTapped(photo: PhotoElement)
        fun onRegionCaptured(worldRect: RectF)
        fun onViewportSettled(visibleWorldRect: RectF, currentScale: Float)
        fun onSelectionChanged(selectedCount: Int)
    }

    var listener: Listener? = null

    // Document state
    private var currentPage: NotePage = NotePage(pageNumber = 1)
    private var pdfBaseBitmap: Bitmap? = null
    private var pdfTileBitmap: Bitmap? = null
    private var pdfTileWorldRect: RectF? = null
    private var photoBitmapProvider: (PhotoElement) -> Bitmap? = { null }

    // Tool configuration
    private var activeTool: PenTool = PenTool.FOUNTAIN_PEN
    private var activeColorArgb: Long = 0xFF111827
    private var activeStrokeWidth: Float = 4.5f
    private var activeShapeKind: ShapeKind = ShapeKind.RECTANGLE
    private var isHandwritingEnabled: Boolean = true
    private var stylusOnlyMode: Boolean = false
    private var isCaptureMode: Boolean = false

    // Zoom & pan transform state (clamped by ZoomController up to 950%)
    private var canvasScale: Float = ZoomController.DEFAULT_ZOOM_SCALE
    private var panX: Float = 0f
    private var panY: Float = 0f
    private var focusedPhotoId: String? = null
    private var baseReferenceScale: Float = ZoomController.DEFAULT_ZOOM_SCALE

    // Offscreen viewport-sized dry-ink bitmap cache (never grows past screen size!)
    private var dryCacheBitmap: Bitmap? = null
    private var dryCacheDirty: Boolean = true
    private var cachedScale: Float = 1f
    private var cachedPanX: Float = 0f
    private var cachedPanY: Float = 0f

    // Input prediction
    private var predictor: MotionEventPredictor? = null

    // Active wet-ink state
    private val activePoints = mutableListOf<StrokePoint>()
    private var strokeDownTimeMs: Long = 0L
    private var isDrawingStroke: Boolean = false
    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f
    private var isPanning: Boolean = false
    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var multiTouchSuppressedStroke: Boolean = false
    private var strokeMayCancelForPinch: Boolean = false

    // Shape drawing preview
    private var shapeStart: PointF? = null
    private var shapeCurrent: PointF? = null

    // Lasso selection & dragging
    private val lassoPathPoints = mutableListOf<PointF>()
    private val selectedIds = mutableSetOf<String>()
    private var isDraggingSelection: Boolean = false
    private var lastDragWorldX: Float = 0f
    private var lastDragWorldY: Float = 0f
    private var eraserCursorWorld: PointF? = null

    // Region capture crop rectangle (in world coordinates)
    private var cropStartWorld: PointF? = null
    private var cropCurrentWorld: PointF? = null

    // Fading laser pointer trail
    private data class LaserPoint(val x: Float, val y: Float, val timeMs: Long)
    private val laserTrail = mutableListOf<LaserPoint>()

    // Paints
    private val paperShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(45, 15, 23, 42)
        style = Paint.Style.FILL
    }
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val cropShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(115, 15, 23, 42)
        style = Paint.Style.FILL
    }
    private val cropBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1B4FD8")
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val lassoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0EA5E9")
        style = Paint.Style.STROKE
        strokeWidth = 3f
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }
    private val eraserRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(160, 239, 68, 68)
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val bitmapBlitPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    // Gesture & settle scheduling
    private val uiHandler = Handler(Looper.getMainLooper())
    private val settleRunnable = Runnable {
        dryCacheDirty = true
        invalidate()
        notifyViewportSettled()
    }
    private val laserFadeRunnable = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            laserTrail.removeAll { now - it.timeMs > 1200L }
            invalidate()
            if (laserTrail.isNotEmpty()) {
                uiHandler.postDelayed(this, 16L)
            }
        }
    }

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                // Cancel tiny accidental wet stroke when a 2-finger pinch starts
                if (isDrawingStroke && (strokeMayCancelForPinch || activePoints.size <= 6)) {
                    isDrawingStroke = false
                    activePoints.clear()
                }
                multiTouchSuppressedStroke = true
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val res = ZoomController.zoomAroundCentroid(
                    currentScale = canvasScale,
                    currentPanX = panX,
                    currentPanY = panY,
                    scaleFactor = detector.scaleFactor,
                    focusX = detector.focusX,
                    focusY = detector.focusY,
                    viewportCenterX = width / 2f,
                    viewportCenterY = height / 2f,
                    baseReferenceScale = baseReferenceScale
                )
                val clampedPan = ZoomController.clampPan(
                    res.panX, res.panY, res.scale,
                    currentPage.width, currentPage.height, width.toFloat(), height.toFloat()
                )
                canvasScale = res.scale
                panX = clampedPan.first
                panY = clampedPan.second
                emitZoomChanged()
                scheduleSettle()
                invalidate()
                return true
            }
        }
    )

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        setLayerType(LAYER_TYPE_HARDWARE, null)
        predictor = runCatching { MotionEventPredictor.newInstance(this) }.getOrNull()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        uiHandler.removeCallbacksAndMessages(null)
        dryCacheBitmap?.recycle()
        dryCacheBitmap = null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            dryCacheBitmap?.recycle()
            dryCacheBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            recomputeBaseReferenceScale()
            canvasScale = ZoomController.clampZoomScale(canvasScale, baseReferenceScale)
            dryCacheDirty = true
            emitZoomChanged()
            scheduleSettle(120L)
        }
    }

    // -------------------------------------------------------------------------
    // Public state setters called from Compose AndroidView update block
    // -------------------------------------------------------------------------

    fun bindPage(page: NotePage, resetView: Boolean) {
        val pageChanged = page.id != currentPage.id
        currentPage = page
        if (resetView || pageChanged) {
            focusedPhotoId = null
            baseReferenceScale = ZoomController.DEFAULT_ZOOM_SCALE
            canvasScale = ZoomController.DEFAULT_ZOOM_SCALE
            panX = 0f
            panY = 0f
            selectedIds.clear()
            listener?.onSelectionChanged(0)
            emitZoomChanged()
            scheduleSettle(100L)
        } else {
            recomputeBaseReferenceScale()
        }
        dryCacheDirty = true
        invalidate()
    }

    fun setPdfBitmaps(baseBitmap: Bitmap?, tileBitmap: Bitmap?, tileWorldRect: RectF?) {
        pdfBaseBitmap = baseBitmap
        pdfTileBitmap = tileBitmap
        pdfTileWorldRect = tileWorldRect
        dryCacheDirty = true
        invalidate()
    }

    fun setPhotoBitmapProvider(provider: (PhotoElement) -> Bitmap?) {
        photoBitmapProvider = provider
        dryCacheDirty = true
        invalidate()
    }

    fun updateToolConfig(
        tool: PenTool,
        colorArgb: Long,
        strokeWidth: Float,
        shapeKind: ShapeKind,
        handwritingEnabled: Boolean,
        stylusOnly: Boolean,
        captureMode: Boolean
    ) {
        val toolChanged = activeTool != tool
        activeTool = tool
        activeColorArgb = colorArgb
        activeStrokeWidth = strokeWidth
        activeShapeKind = shapeKind
        isHandwritingEnabled = handwritingEnabled
        stylusOnlyMode = stylusOnly
        isCaptureMode = captureMode
        if (toolChanged && tool != PenTool.LASSO && selectedIds.isNotEmpty()) {
            selectedIds.clear()
            listener?.onSelectionChanged(0)
            dryCacheDirty = true
        }
        if (!captureMode) {
            cropStartWorld = null
            cropCurrentWorld = null
        }
        invalidate()
    }

    fun setZoomPercent(percent: Int) {
        val targetScale = ZoomController.scaleFromPercent(percent, baseReferenceScale)
        canvasScale = ZoomController.clampZoomScale(targetScale, baseReferenceScale)
        val clampedPan = ZoomController.clampPan(
            panX, panY, canvasScale,
            currentPage.width, currentPage.height, width.toFloat(), height.toFloat()
        )
        panX = clampedPan.first
        panY = clampedPan.second
        emitZoomChanged()
        scheduleSettle(60L)
        invalidate()
    }

    fun resetZoomFitPage() {
        focusedPhotoId = null
        baseReferenceScale = ZoomController.DEFAULT_ZOOM_SCALE
        canvasScale = ZoomController.DEFAULT_ZOOM_SCALE
        panX = 0f
        panY = 0f
        dryCacheDirty = true
        emitZoomChanged()
        scheduleSettle(60L)
        invalidate()
    }

    /**
     * Calibrates 100% zoom to the full size of [photo], enabling smooth micro-writing
     * right up to **950% del tamaño total de la foto** (strictly clamped).
     */
    fun focusOnPhoto(photo: PhotoElement?) {
        if (photo == null || width <= 0 || height <= 0) {
            resetZoomFitPage()
            return
        }
        focusedPhotoId = photo.id
        baseReferenceScale = ZoomController.computePhotoFitScale(
            photo = photo,
            pageWidth = currentPage.width,
            pageHeight = currentPage.height,
            viewportWidth = width.toFloat(),
            viewportHeight = height.toFloat()
        )
        val centered = ZoomController.centerOnPhotoAt100(
            photo = photo,
            pageWidth = currentPage.width,
            pageHeight = currentPage.height,
            viewportWidth = width.toFloat(),
            viewportHeight = height.toFloat()
        )
        canvasScale = ZoomController.clampZoomScale(centered.scale, baseReferenceScale)
        panX = centered.panX
        panY = centered.panY
        dryCacheDirty = true
        emitZoomChanged()
        scheduleSettle(60L)
        invalidate()
    }

    fun deleteSelectedElements() {
        if (selectedIds.isEmpty()) return
        val updated = currentPage.copy(
            strokes = currentPage.strokes.filterNot { selectedIds.contains(it.id) },
            shapes = currentPage.shapes.filterNot { selectedIds.contains(it.id) },
            textBoxes = currentPage.textBoxes.filterNot { selectedIds.contains(it.id) },
            photos = currentPage.photos.filterNot { selectedIds.contains(it.id) }
        )
        selectedIds.clear()
        listener?.onSelectionChanged(0)
        currentPage = updated
        dryCacheDirty = true
        listener?.onPageMutated(updated, pushUndo = true)
        invalidate()
    }

    fun clearSelection() {
        if (selectedIds.isNotEmpty()) {
            selectedIds.clear()
            listener?.onSelectionChanged(0)
            dryCacheDirty = true
            invalidate()
        }
    }

    fun getCurrentVisibleWorldRect(): RectF {
        val topLeft = screenToWorld(0f, 0f)
        val bottomRight = screenToWorld(width.toFloat(), height.toFloat())
        return RectF(topLeft.x, topLeft.y, bottomRight.x, bottomRight.y)
    }

    private fun recomputeBaseReferenceScale() {
        val fId = focusedPhotoId
        if (fId == null || width <= 0 || height <= 0) {
            baseReferenceScale = ZoomController.DEFAULT_ZOOM_SCALE
            return
        }
        val photo = currentPage.photos.firstOrNull { it.id == fId }
        if (photo == null) {
            focusedPhotoId = null
            baseReferenceScale = ZoomController.DEFAULT_ZOOM_SCALE
        } else {
            baseReferenceScale = ZoomController.computePhotoFitScale(
                photo = photo,
                pageWidth = currentPage.width,
                pageHeight = currentPage.height,
                viewportWidth = width.toFloat(),
                viewportHeight = height.toFloat()
            )
        }
    }

    private fun emitZoomChanged() {
        val percent = ZoomController.toDisplayPercent(canvasScale, baseReferenceScale)
        listener?.onZoomPercentChanged(percent, focusedPhotoId != null)
    }

    private fun scheduleSettle(delayMs: Long = 80L) {
        uiHandler.removeCallbacks(settleRunnable)
        uiHandler.postDelayed(settleRunnable, delayMs)
    }

    private fun notifyViewportSettled() {
        if (width <= 0 || height <= 0) return
        listener?.onViewportSettled(getCurrentVisibleWorldRect(), canvasScale)
    }

    // -------------------------------------------------------------------------
    // Coordinate Transforms (Screen px <-> Logical Page units)
    // -------------------------------------------------------------------------

    private fun effectivePxPerUnit(scale: Float = canvasScale): Float {
        val fit = ZoomController.computePageFitScale(
            currentPage.width, currentPage.height, width.toFloat(), height.toFloat()
        )
        return fit * scale
    }

    private fun screenToWorld(sx: Float, sy: Float): PointF {
        val ppu = effectivePxPerUnit()
        val wx = (sx - width / 2f - panX) / ppu + currentPage.width / 2f
        val wy = (sy - height / 2f - panY) / ppu + currentPage.height / 2f
        return PointF(wx, wy)
    }

    private fun applyWorldTransform(canvas: Canvas, scale: Float, px: Float, py: Float) {
        val ppu = effectivePxPerUnit(scale)
        canvas.translate(width / 2f + px, height / 2f + py)
        canvas.scale(ppu, ppu)
        canvas.translate(-currentPage.width / 2f, -currentPage.height / 2f)
    }

    // -------------------------------------------------------------------------
    // Dual-Layer Hardware-Accelerated Rendering
    // -------------------------------------------------------------------------

    private fun rebuildDryCache() {
        val bmp = dryCacheBitmap ?: return
        val cacheCanvas = Canvas(bmp)
        cacheCanvas.drawColor(Color.parseColor("#E5E9F2"))

        cacheCanvas.save()
        applyWorldTransform(cacheCanvas, canvasScale, panX, panY)

        // Subtle GoodNotes paper drop shadow
        val shadowOffset = 8f / canvasScale.coerceAtLeast(1f)
        cacheCanvas.drawRect(
            shadowOffset,
            shadowOffset,
            currentPage.width + shadowOffset,
            currentPage.height + shadowOffset,
            paperShadowPaint
        )

        // Paper template or base PDF page
        PaperRenderer.drawPageBackground(
            canvas = cacheCanvas,
            page = currentPage,
            pdfBaseBitmap = pdfBaseBitmap
        )

        // High-resolution zoomed PDF tile (keeps PDFs razor-sharp all the way to 950%!)
        val tile = pdfTileBitmap
        val tileRect = pdfTileWorldRect
        if (tile != null && !tile.isRecycled && tileRect != null && currentPage.pdfPageIndex != null) {
            cacheCanvas.drawBitmap(tile, null, tileRect, bitmapBlitPaint)
        }

        // Vector ink, highlighters, shapes, text boxes, photos
        PaperRenderer.drawPageElements(
            canvas = cacheCanvas,
            page = currentPage,
            photoProvider = photoBitmapProvider,
            selectedIds = selectedIds,
            focusedPhotoId = focusedPhotoId
        )

        cacheCanvas.restore()

        cachedScale = canvasScale
        cachedPanX = panX
        cachedPanY = panY
        dryCacheDirty = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val isTransforming = abs(canvasScale - cachedScale) > 0.001f ||
            abs(panX - cachedPanX) > 0.5f ||
            abs(panY - cachedPanY) > 0.5f

        if (dryCacheDirty && !isTransforming) {
            rebuildDryCache()
        }

        val cache = dryCacheBitmap
        if (cache != null && !cache.isRecycled) {
            if (!isTransforming) {
                canvas.drawBitmap(cache, 0f, 0f, null)
            } else {
                // Fast GPU-transformed preview blit during active pinch/pan at 120fps
                canvas.drawColor(Color.parseColor("#E5E9F2"))
                val ratio = canvasScale / cachedScale.coerceAtLeast(0.01f)
                val cx = width / 2f
                val cy = height / 2f
                canvas.save()
                canvas.translate(cx + panX, cy + panY)
                canvas.scale(ratio, ratio)
                canvas.translate(-(cx + cachedPanX), -(cy + cachedPanY))
                canvas.drawBitmap(cache, 0f, 0f, bitmapBlitPaint)
                canvas.restore()
            }
        }

        // Live wet-ink & interactive overlays in world space
        canvas.save()
        applyWorldTransform(canvas, canvasScale, panX, panY)

        if (isDrawingStroke && activePoints.isNotEmpty()) {
            val predicted = computePredictedWorldPoint()
            PaperRenderer.drawPoints(
                canvas = canvas,
                points = activePoints,
                tool = activeTool,
                colorArgb = activeColorArgb.toInt(),
                baseWidth = activeStrokeWidth,
                isHighlighter = activeTool == PenTool.HIGHLIGHTER,
                predictedTip = predicted
            )
        }

        val sStart = shapeStart
        val sCurr = shapeCurrent
        if (sStart != null && sCurr != null && activeTool == PenTool.SHAPES) {
            PaperRenderer.drawShape(
                canvas,
                ShapeElement(
                    kind = activeShapeKind,
                    startX = sStart.x,
                    startY = sStart.y,
                    endX = sCurr.x,
                    endY = sCurr.y,
                    colorArgb = activeColorArgb,
                    strokeWidth = activeStrokeWidth
                )
            )
        }

        if (lassoPathPoints.size >= 2) {
            val path = Path().apply {
                moveTo(lassoPathPoints[0].x, lassoPathPoints[0].y)
                for (i in 1 until lassoPathPoints.size) lineTo(lassoPathPoints[i].x, lassoPathPoints[i].y)
            }
            lassoPaint.strokeWidth = 3f / canvasScale.coerceAtLeast(0.5f)
            canvas.drawPath(path, lassoPaint)
        }

        eraserCursorWorld?.let { pt ->
            val r = (activeStrokeWidth * 3.2f).coerceIn(18f, 65f)
            eraserRingPaint.strokeWidth = 2.5f / canvasScale.coerceAtLeast(0.5f)
            canvas.drawCircle(pt.x, pt.y, r, eraserRingPaint)
        }

        if (laserTrail.size >= 2) {
            val now = SystemClock.uptimeMillis()
            for (i in 1 until laserTrail.size) {
                val p0 = laserTrail[i - 1]
                val p1 = laserTrail[i]
                val age = (now - p1.timeMs).coerceIn(0L, 1200L)
                val alpha = ((1f - age / 1200f) * 235f).toInt().coerceIn(0, 255)
                overlayPaint.color = Color.argb(alpha, 239, 68, 68)
                overlayPaint.strokeWidth = 10f / canvasScale.coerceAtLeast(0.8f)
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, overlayPaint)
                overlayPaint.color = Color.argb(alpha, 255, 255, 255)
                overlayPaint.strokeWidth = 4f / canvasScale.coerceAtLeast(0.8f)
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, overlayPaint)
            }
        }

        canvas.restore()

        // Region capture crop rectangle overlay
        val cStart = cropStartWorld
        val cCurr = cropCurrentWorld
        if (isCaptureMode && cStart != null && cCurr != null) {
            val rect = worldRectToScreen(
                RectF(
                    min(cStart.x, cCurr.x),
                    min(cStart.y, cCurr.y),
                    max(cStart.x, cCurr.x),
                    max(cStart.y, cCurr.y)
                )
            )
            // Shade outside capture box
            canvas.drawRect(0f, 0f, width.toFloat(), rect.top, cropShadePaint)
            canvas.drawRect(0f, rect.bottom, width.toFloat(), height.toFloat(), cropShadePaint)
            canvas.drawRect(0f, rect.top, rect.left, rect.bottom, cropShadePaint)
            canvas.drawRect(rect.right, rect.top, width.toFloat(), rect.bottom, cropShadePaint)
            canvas.drawRect(rect, cropBorderPaint)
        }
    }

    private fun worldRectToScreen(r: RectF): RectF {
        val ppu = effectivePxPerUnit()
        val l = (r.left - currentPage.width / 2f) * ppu + width / 2f + panX
        val t = (r.top - currentPage.height / 2f) * ppu + height / 2f + panY
        val ri = (r.right - currentPage.width / 2f) * ppu + width / 2f + panX
        val b = (r.bottom - currentPage.height / 2f) * ppu + height / 2f + panY
        return RectF(l, t, ri, b)
    }

    private fun computePredictedWorldPoint(): StrokePoint? {
        val predEvent = runCatching { predictor?.predict() }.getOrNull() ?: return null
        if (predEvent.pointerCount == 0) {
            predEvent.recycle()
            return null
        }
        val wp = screenToWorld(predEvent.getX(0), predEvent.getY(0))
        val p = predEvent.getPressure(0).coerceIn(0.15f, 1.0f)
        predEvent.recycle()
        val last = activePoints.lastOrNull()
        // Reject wild jump predictions
        if (last != null && hypot((wp.x - last.x).toDouble(), (wp.y - last.y).toDouble()) > 120.0) {
            return null
        }
        return StrokePoint(wp.x, wp.y, pressure = p)
    }

    // -------------------------------------------------------------------------
    // Touch & Stylus Dispatch (Low-Latency Unbuffered + Palm Rejection)
    // -------------------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val toolType = event.getToolType(0)
        val isStylus = toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER
        if (isStylus && event.actionMasked == MotionEvent.ACTION_DOWN) {
            requestUnbufferedDispatch(event)
        }

        // Feed predictor for stylus / active drawing
        if (isHandwritingEnabled && (!stylusOnlyMode || isStylus)) {
            runCatching { predictor?.record(event) }
        }

        // Region capture mode takes top priority
        if (isCaptureMode) {
            return handleCaptureTouch(event)
        }

        // Two-finger pinch zoom always works cleanly
        scaleDetector.onTouchEvent(event)

        if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN && event.pointerCount >= 2) {
            if (isDrawingStroke && (strokeMayCancelForPinch || activePoints.size <= 8)) {
                isDrawingStroke = false
                activePoints.clear()
                invalidate()
            }
            multiTouchSuppressedStroke = true
            isPanning = true
            lastTouchX = (event.getX(0) + event.getX(1)) / 2f
            lastTouchY = (event.getY(0) + event.getY(1)) / 2f
            return true
        }

        if (event.actionMasked == MotionEvent.ACTION_MOVE && event.pointerCount >= 2 && !scaleDetector.isInProgress) {
            val midX = (event.getX(0) + event.getX(1)) / 2f
            val midY = (event.getY(0) + event.getY(1)) / 2f
            val dx = midX - lastTouchX
            val dy = midY - lastTouchY
            val clamped = ZoomController.clampPan(
                panX + dx, panY + dy, canvasScale,
                currentPage.width, currentPage.height, width.toFloat(), height.toFloat()
            )
            panX = clamped.first
            panY = clamped.second
            lastTouchX = midX
            lastTouchY = midY
            scheduleSettle()
            invalidate()
            return true
        }

        // Handwriting disabled OR finger in stylus-only mode => smooth pan & photo tap
        val shouldPanInsteadOfWrite = !isHandwritingEnabled || (stylusOnlyMode && !isStylus)
        if (shouldPanInsteadOfWrite || multiTouchSuppressedStroke) {
            return handleReadPanTouch(event)
        }

        // Auto-switch to stroke eraser if hardware stylus eraser end or barrel button held
        val isHardwareEraser = toolType == MotionEvent.TOOL_TYPE_ERASER ||
            (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
        val effectiveTool = if (isHardwareEraser) PenTool.ERASER_STROKE else activeTool

        return when (effectiveTool) {
            PenTool.FOUNTAIN_PEN,
            PenTool.BALLPOINT_PEN,
            PenTool.BRUSH_PEN,
            PenTool.HIGHLIGHTER -> handleInkTouch(event, effectiveTool)

            PenTool.ERASER_STROKE,
            PenTool.ERASER_AREA -> handleEraserTouch(event, effectiveTool == PenTool.ERASER_STROKE)

            PenTool.SHAPES -> handleShapeTouch(event)
            PenTool.LASSO -> handleLassoTouch(event)
            PenTool.TEXT_BOX -> handleTextBoxTap(event)
            PenTool.LASER_POINTER -> handleLaserTouch(event)
        }
    }

    private fun handleCaptureTouch(event: MotionEvent): Boolean {
        val wp = screenToWorld(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cropStartWorld = wp
                cropCurrentWorld = wp
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                cropCurrentWorld = wp
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val s = cropStartWorld
                val e = wp
                cropStartWorld = null
                cropCurrentWorld = null
                invalidate()
                if (s != null) {
                    val rect = RectF(
                        min(s.x, e.x).coerceIn(0f, currentPage.width),
                        min(s.y, e.y).coerceIn(0f, currentPage.height),
                        max(s.x, e.x).coerceIn(0f, currentPage.width),
                        max(s.y, e.y).coerceIn(0f, currentPage.height)
                    )
                    if (rect.width() >= 20f && rect.height() >= 20f) {
                        listener?.onRegionCaptured(rect)
                    }
                }
            }
        }
        return true
    }

    private var readDownX = 0f
    private var readDownY = 0f
    private var readMoved = false

    private fun handleReadPanTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                lastTouchX = event.x
                lastTouchY = event.y
                readDownX = event.x
                readDownY = event.y
                readMoved = false
                isPanning = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount == 1 && !scaleDetector.isInProgress) {
                    val idx = event.findPointerIndex(activePointerId)
                    if (idx >= 0) {
                        val x = event.getX(idx)
                        val y = event.getY(idx)
                        if (hypot((x - readDownX).toDouble(), (y - readDownY).toDouble()) > 12.0) {
                            readMoved = true
                        }
                        val dx = x - lastTouchX
                        val dy = y - lastTouchY
                        val clamped = ZoomController.clampPan(
                            panX + dx, panY + dy, canvasScale,
                            currentPage.width, currentPage.height, width.toFloat(), height.toFloat()
                        )
                        panX = clamped.first
                        panY = clamped.second
                        lastTouchX = x
                        lastTouchY = y
                        scheduleSettle()
                        invalidate()
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (event.actionMasked == MotionEvent.ACTION_UP && !readMoved && !multiTouchSuppressedStroke) {
                    val wp = screenToWorld(event.x, event.y)
                    val hitPhoto = findPhotoAt(wp.x, wp.y)
                    if (hitPhoto != null) {
                        listener?.onPhotoTapped(hitPhoto)
                    } else {
                        val hitTb = findTextBoxAt(wp.x, wp.y)
                        if (hitTb != null) {
                            listener?.onRequestTextBoxAt(hitTb.x, hitTb.y, hitTb)
                        }
                    }
                }
                isPanning = false
                multiTouchSuppressedStroke = false
                activePointerId = MotionEvent.INVALID_POINTER_ID
            }
        }
        return true
    }

    private fun handleInkTouch(event: MotionEvent, tool: PenTool): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePoints.clear()
                strokeDownTimeMs = SystemClock.uptimeMillis()
                strokeMayCancelForPinch = event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
                isDrawingStroke = true
                val wp = screenToWorld(event.x, event.y)
                activePoints.add(
                    StrokePoint(
                        x = wp.x,
                        y = wp.y,
                        pressure = event.pressure.coerceIn(0.15f, 1.0f),
                        timestampDeltaMs = 0
                    )
                )
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isDrawingStroke) return true
                val now = SystemClock.uptimeMillis()
                if (now - strokeDownTimeMs > 120L) {
                    strokeMayCancelForPinch = false
                }
                // Include ALL historical batched digitizer points for maximum smoothness!
                for (h in 0 until event.historySize) {
                    val hwp = screenToWorld(event.getHistoricalX(h), event.getHistoricalY(h))
                    val dt = (event.getHistoricalEventTime(h) - strokeDownTimeMs).toInt().coerceAtLeast(0)
                    activePoints.add(
                        StrokePoint(
                            x = hwp.x,
                            y = hwp.y,
                            pressure = event.getHistoricalPressure(h).coerceIn(0.15f, 1.0f),
                            timestampDeltaMs = dt
                        )
                    )
                }
                val wp = screenToWorld(event.x, event.y)
                val dt = (now - strokeDownTimeMs).toInt().coerceAtLeast(0)
                activePoints.add(
                    StrokePoint(
                        x = wp.x,
                        y = wp.y,
                        pressure = event.pressure.coerceIn(0.15f, 1.0f),
                        timestampDeltaMs = dt
                    )
                )
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                if (isDrawingStroke && activePoints.isNotEmpty()) {
                    val stroke = InkStroke(
                        tool = tool,
                        colorArgb = activeColorArgb,
                        baseWidth = activeStrokeWidth,
                        isHighlighter = tool == PenTool.HIGHLIGHTER,
                        points = activePoints.toList()
                    )
                    val updated = currentPage.copy(strokes = currentPage.strokes + stroke)
                    currentPage = updated
                    // Stamp directly onto cached bitmap if not transforming for instant dry handoff
                    val cache = dryCacheBitmap
                    if (cache != null && !cache.isRecycled && !dryCacheDirty) {
                        val c = Canvas(cache)
                        c.save()
                        applyWorldTransform(c, canvasScale, panX, panY)
                        if (stroke.isHighlighter) {
                            dryCacheDirty = true // preserve proper z-order underneath opaque ink
                        } else {
                            PaperRenderer.drawStroke(c, stroke)
                        }
                        c.restore()
                    } else {
                        dryCacheDirty = true
                    }
                    listener?.onPageMutated(updated, pushUndo = true)
                }
                isDrawingStroke = false
                activePoints.clear()
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                isDrawingStroke = false
                activePoints.clear()
                invalidate()
            }
        }
        return true
    }

    private var eraserPushedUndo = false

    private fun handleEraserTouch(event: MotionEvent, eraseWholeStroke: Boolean): Boolean {
        val wp = screenToWorld(event.x, event.y)
        val radius = (activeStrokeWidth * 3.2f).coerceIn(18f, 65f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                eraserPushedUndo = false
                eraserCursorWorld = wp
                performErase(wp.x, wp.y, radius, eraseWholeStroke)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                eraserCursorWorld = wp
                performErase(wp.x, wp.y, radius, eraseWholeStroke)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                eraserCursorWorld = null
                invalidate()
            }
        }
        return true
    }

    private fun performErase(wx: Float, wy: Float, radius: Float, wholeStroke: Boolean) {
        var changed = false
        val newStrokes = mutableListOf<InkStroke>()
        for (stroke in currentPage.strokes) {
            val hit = stroke.points.any {
                hypot((it.x - wx).toDouble(), (it.y - wy).toDouble()) <= radius + stroke.baseWidth * 0.5f
            }
            if (!hit) {
                newStrokes.add(stroke)
                continue
            }
            changed = true
            if (!wholeStroke) {
                // Split stroke cleanly around erased zone
                val segments = mutableListOf<MutableList<StrokePoint>>()
                var current = mutableListOf<StrokePoint>()
                for (pt in stroke.points) {
                    val d = hypot((pt.x - wx).toDouble(), (pt.y - wy).toDouble())
                    if (d <= radius + stroke.baseWidth * 0.5f) {
                        if (current.size >= 2) segments.add(current)
                        current = mutableListOf()
                    } else {
                        current.add(pt)
                    }
                }
                if (current.size >= 2) segments.add(current)
                for (seg in segments) {
                    newStrokes.add(stroke.copy(id = com.inknotes.tablet.model.newId(), points = seg))
                }
            }
        }
        val newShapes = if (wholeStroke) {
            currentPage.shapes.filterNot { shape ->
                val near = distToSegment(wx, wy, shape.startX, shape.startY, shape.endX, shape.endY) <= radius
                if (near) changed = true
                near
            }
        } else {
            currentPage.shapes
        }
        if (changed) {
            val updated = currentPage.copy(strokes = newStrokes, shapes = newShapes)
            currentPage = updated
            dryCacheDirty = true
            listener?.onPageMutated(updated, pushUndo = !eraserPushedUndo)
            eraserPushedUndo = true
        }
    }

    private fun handleShapeTouch(event: MotionEvent): Boolean {
        val wp = screenToWorld(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                shapeStart = wp
                shapeCurrent = wp
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                shapeCurrent = wp
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val start = shapeStart
                if (start != null && hypot((wp.x - start.x).toDouble(), (wp.y - start.y).toDouble()) >= 12.0) {
                    val shape = ShapeElement(
                        kind = activeShapeKind,
                        startX = start.x,
                        startY = start.y,
                        endX = wp.x,
                        endY = wp.y,
                        colorArgb = activeColorArgb,
                        strokeWidth = activeStrokeWidth
                    )
                    val updated = currentPage.copy(shapes = currentPage.shapes + shape)
                    currentPage = updated
                    dryCacheDirty = true
                    listener?.onPageMutated(updated, pushUndo = true)
                }
                shapeStart = null
                shapeCurrent = null
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                shapeStart = null
                shapeCurrent = null
                invalidate()
            }
        }
        return true
    }

    private fun handleLassoTouch(event: MotionEvent): Boolean {
        val wp = screenToWorld(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (selectedIds.isNotEmpty() && isPointNearSelection(wp.x, wp.y)) {
                    isDraggingSelection = true
                    lastDragWorldX = wp.x
                    lastDragWorldY = wp.y
                } else {
                    selectedIds.clear()
                    listener?.onSelectionChanged(0)
                    lassoPathPoints.clear()
                    lassoPathPoints.add(wp)
                    dryCacheDirty = true
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDraggingSelection) {
                    val dx = wp.x - lastDragWorldX
                    val dy = wp.y - lastDragWorldY
                    lastDragWorldX = wp.x
                    lastDragWorldY = wp.y
                    translateSelection(dx, dy)
                } else {
                    lassoPathPoints.add(wp)
                }
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                if (isDraggingSelection) {
                    isDraggingSelection = false
                    listener?.onPageMutated(currentPage, pushUndo = true)
                } else if (lassoPathPoints.size >= 3) {
                    val minX = lassoPathPoints.minOf { it.x }
                    val maxX = lassoPathPoints.maxOf { it.x }
                    val minY = lassoPathPoints.minOf { it.y }
                    val maxY = lassoPathPoints.maxOf { it.y }
                    val bounds = RectF(minX, minY, maxX, maxY)
                    selectedIds.clear()
                    currentPage.strokes.forEach { s ->
                        if (s.points.any { bounds.contains(it.x, it.y) }) selectedIds.add(s.id)
                    }
                    currentPage.shapes.forEach { sh ->
                        if (bounds.contains(sh.startX, sh.startY) || bounds.contains(sh.endX, sh.endY)) {
                            selectedIds.add(sh.id)
                        }
                    }
                    currentPage.textBoxes.forEach { tb ->
                        if (bounds.contains(tb.x + 20f, tb.y + 20f)) selectedIds.add(tb.id)
                    }
                    currentPage.photos.forEach { ph ->
                        val r = RectF(ph.x, ph.y, ph.x + ph.width, ph.y + ph.height)
                        if (RectF.intersects(bounds, r)) selectedIds.add(ph.id)
                    }
                    lassoPathPoints.clear()
                    dryCacheDirty = true
                    listener?.onSelectionChanged(selectedIds.size)
                } else {
                    // Single tap in Lasso selects photo/textbox cleanly
                    lassoPathPoints.clear()
                    val hitPhoto = findPhotoAt(wp.x, wp.y)
                    if (hitPhoto != null) {
                        listener?.onPhotoTapped(hitPhoto)
                    }
                }
                invalidate()
            }
        }
        return true
    }

    private fun handleTextBoxTap(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val wp = screenToWorld(event.x, event.y)
            val existing = findTextBoxAt(wp.x, wp.y)
            listener?.onRequestTextBoxAt(
                existing?.x ?: wp.x.coerceIn(24f, currentPage.width - 260f),
                existing?.y ?: wp.y.coerceIn(24f, currentPage.height - 120f),
                existing
            )
        }
        return true
    }

    private fun handleLaserTouch(event: MotionEvent): Boolean {
        val wp = screenToWorld(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                laserTrail.add(LaserPoint(wp.x, wp.y, SystemClock.uptimeMillis()))
                uiHandler.removeCallbacks(laserFadeRunnable)
                uiHandler.post(laserFadeRunnable)
                invalidate()
            }
        }
        return true
    }

    private fun isPointNearSelection(wx: Float, wy: Float): Boolean {
        val pad = 42f
        if (currentPage.strokes.any { s ->
                selectedIds.contains(s.id) && s.points.any {
                    abs(it.x - wx) <= pad && abs(it.y - wy) <= pad
                }
            }
        ) return true
        if (currentPage.photos.any { p ->
                selectedIds.contains(p.id) &&
                    wx in (p.x - pad)..(p.x + p.width + pad) &&
                    wy in (p.y - pad)..(p.y + p.height + pad)
            }
        ) return true
        if (currentPage.textBoxes.any { t ->
                selectedIds.contains(t.id) &&
                    wx in (t.x - pad)..(t.x + t.width + pad) &&
                    wy in (t.y - pad)..(t.y + 180f)
            }
        ) return true
        return false
    }

    private fun translateSelection(dx: Float, dy: Float) {
        currentPage = currentPage.copy(
            strokes = currentPage.strokes.map { s ->
                if (selectedIds.contains(s.id)) s.copy(points = s.points.map { it.copy(x = it.x + dx, y = it.y + dy) }) else s
            },
            shapes = currentPage.shapes.map { sh ->
                if (selectedIds.contains(sh.id)) sh.copy(
                    startX = sh.startX + dx, startY = sh.startY + dy,
                    endX = sh.endX + dx, endY = sh.endY + dy
                ) else sh
            },
            textBoxes = currentPage.textBoxes.map { tb ->
                if (selectedIds.contains(tb.id)) tb.copy(x = tb.x + dx, y = tb.y + dy) else tb
            },
            photos = currentPage.photos.map { ph ->
                if (selectedIds.contains(ph.id)) ph.copy(x = ph.x + dx, y = ph.y + dy) else ph
            }
        )
        dryCacheDirty = true
    }

    private fun findPhotoAt(wx: Float, wy: Float): PhotoElement? =
        currentPage.photos.lastOrNull { p ->
            wx in p.x..(p.x + p.width) && wy in p.y..(p.y + p.height)
        }

    private fun findTextBoxAt(wx: Float, wy: Float): TextBoxElement? =
        currentPage.textBoxes.lastOrNull { t ->
            wx in (t.x - 16f)..(t.x + t.width + 16f) && wy in (t.y - 16f)..(t.y + 220f)
        }

    private fun distToSegment(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        val lenSq = dx * dx + dy * dy
        if (lenSq == 0f) return hypot((px - x1).toDouble(), (py - y1).toDouble()).toFloat()
        val t = (((px - x1) * dx + (py - y1) * dy) / lenSq).coerceIn(0f, 1f)
        val cx = x1 + t * dx
        val cy = y1 + t * dy
        return hypot((px - cx).toDouble(), (py - cy).toDouble()).toFloat()
    }
}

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
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.input.motionprediction.MotionEventPredictor
import com.inknotes.tablet.model.InkStroke
import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.PaperSize
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.PhotoElement
import com.inknotes.tablet.model.ScribbleSensitivity
import com.inknotes.tablet.model.ShapeElement
import com.inknotes.tablet.model.ShapeKind
import com.inknotes.tablet.model.StrokePoint
import com.inknotes.tablet.model.TextBoxElement
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Bulletproof hardware-accelerated tablet handwriting view combining GoodNotes + Samsung Notes UX:
 *
 * **Fixes the disappearing/invisible ink bug permanently:**
 * 1. Tracks the active drawing pointer by `drawingPointerId` + `findPointerIndex(id)` so resting
 *    palms never hijack index `0` or suppress stylus strokes (`ACTION_POINTER_DOWN` stylus priority!).
 * 2. Guarded `bindPage(page, syncGeneration, resetView)` prevents Compose recompositions from
 *    overwriting freshly drawn strokes with stale state snapshots.
 * 3. Synchronous dry-cache rebuild guarantees committed ink stays visible on the exact lift frame.
 *
 * **Smart Writing Studio features:**
 * - Live + post-stroke stabilization (`stabilizationLevel 0..1`).
 * - **Hold-to-Shape** (`420ms` hold snaps line, arrow, oval/circle, triangle, or rect/square).
 * - **Scribble-to-Erase** (zig-zag back-and-forth over existing ink deletes it cleanly).
 * - **Auto-straighten highlighter** + **Erase-highlighter-only** mode.
 * - Full opacity, angled Calligraphy nib, soft Pencil, **950% max writing zoom** (page or photo).
 */
class InkCanvasView(context: Context) : View(context) {

    interface Listener {
        fun onPageMutated(updatedPage: NotePage, pushUndo: Boolean)
        fun onZoomPercentChanged(displayPercent: Int, isPhotoFocused: Boolean)
        fun onRequestTextBoxAt(pageX: Float, pageY: Float, existing: TextBoxElement?)
        fun onPhotoTapped(photo: PhotoElement)
        fun onActivePhotoChanged(photo: PhotoElement?)
        fun onScrollToAdjacentPage(delta: Int)
        fun onRegionCaptured(worldRect: RectF)
        fun onViewportSettled(visibleWorldRect: RectF, currentScale: Float)
        fun onSelectionChanged(selectedCount: Int, hasLassoRegion: Boolean)
        fun onEraserGestureFinished()
        fun onSmartActionFeedback(messageEs: String)
    }

    var listener: Listener? = null

    // Document state & generation guard (stops stale Compose recompositions from wiping strokes!)
    private var currentPage: NotePage = NotePage(pageNumber = 1)
    private var prevPage: NotePage? = null
    private var nextPage: NotePage? = null
    private var currentPageIndex: Int = 0
    private var totalPageCount: Int = 1
    private var lastAppliedSyncGeneration: Long = -1L
    private var deskBackgroundColor: Int = Color.parseColor("#E5E9F2")
    private var pdfBaseBitmap: Bitmap? = null
    private var pdfTileBitmap: Bitmap? = null
    private var pdfTileWorldRect: RectF? = null
    private var photoBitmapProvider: (PhotoElement) -> Bitmap? = { null }

    // Tool configuration
    private var activeTool: PenTool = PenTool.FOUNTAIN_PEN
    private var activeColorArgb: Long = 0xFF111827
    private var activeStrokeWidth: Float = 4.5f
    private var activeOpacity: Float = 1.0f
    private var activeEraserWidth: Float = 26f
    private var activeShapeKind: ShapeKind = ShapeKind.RECTANGLE
    private var isHandwritingEnabled: Boolean = true
    private var stylusOnlyMode: Boolean = false
    private var isCaptureMode: Boolean = false

    // Smart writing assistance settings
    private var stabilizationLevel: Float = 0.45f
    private var holdToShapeEnabled: Boolean = true
    private var scribbleToEraseEnabled: Boolean = true
    private var autoStraightHighlighter: Boolean = true
    private var eraseHighlighterOnly: Boolean = false
    private var autoDeselectEraser: Boolean = false
    private var shapeFillEnabled: Boolean = true
    private var scribbleSensitivity: ScribbleSensitivity = ScribbleSensitivity.LOW

    // Zoom & pan transform state (clamped by ZoomController strictly up to 950%)
    private var canvasScale: Float = ZoomController.DEFAULT_ZOOM_SCALE
    private var panX: Float = 0f
    private var panY: Float = 0f
    private var focusedPhotoId: String? = null
    private var baseReferenceScale: Float = ZoomController.DEFAULT_ZOOM_SCALE

    // Offscreen viewport-sized dry-ink bitmap cache (never grows past screen size!)
    private var dryCacheBitmap: Bitmap? = null
    private var dryCacheDirty: Boolean = true
    private var isViewportTransforming: Boolean = false
    private var cachedScale: Float = 1f
    private var cachedPanX: Float = 0f
    private var cachedPanY: Float = 0f

    // Input prediction
    private var predictor: MotionEventPredictor? = null

    // Per-pointer active drawing tracking (fixes palm+stylus multi-touch collision!)
    private val activePoints = mutableListOf<StrokePoint>()
    private var drawingPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var drawingWithStylus: Boolean = false
    private var drawingToolInFlight: PenTool = PenTool.FOUNTAIN_PEN
    private var isDrawingStroke: Boolean = false
    private var strokeDownTimeMs: Long = 0L
    private var strokeDownScreenX: Float = 0f
    private var strokeDownScreenY: Float = 0f
    private var strokeMovedPx: Float = 0f
    private var lastLiveWorldPoint: StrokePoint? = null

    // Hold-to-Shape state
    private var heldPreviewShape: ShapeElement? = null
    private var holdAnchorScreenX: Float = 0f
    private var holdAnchorScreenY: Float = 0f

    // Pan / pinch tracking
    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f
    private var activePanPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var multiTouchPanActive: Boolean = false
    private var readDownX: Float = 0f
    private var readDownY: Float = 0f
    private var readMoved: Boolean = false

    // Shape tool preview
    private var shapeStart: PointF? = null
    private var shapeCurrent: PointF? = null

    // Lasso selection & dragging
    private val lassoPathPoints = mutableListOf<PointF>()
    private val selectedIds = mutableSetOf<String>()
    private var activeLassoBoundsWorld: RectF? = null
    private var isDraggingSelection: Boolean = false
    private var lastDragWorldX: Float = 0f
    private var lastDragWorldY: Float = 0f
    private var eraserCursorWorld: PointF? = null
    private var eraserPushedUndo: Boolean = false

    // Direct on-canvas photo move & corner resize state
    private enum class PhotoDragMode { NONE, MOVE, RESIZE_TL, RESIZE_TR, RESIZE_BL, RESIZE_BR }
    private var activePhotoId: String? = null
    private var photoDragMode: PhotoDragMode = PhotoDragMode.NONE
    private var photoDragPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private val photoDragStartWorld = PointF()
    private val photoInitialRect = RectF()
    private var photoMovedDuringDrag: Boolean = false

    // Region capture crop rectangle (world coordinates)
    private var cropStartWorld: PointF? = null
    private var cropCurrentWorld: PointF? = null

    // Fading laser pointer trail
    private data class LaserPoint(val x: Float, val y: Float, val timeMs: Long)
    private val laserTrail = mutableListOf<LaserPoint>()

    // Paints
    private val paperShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(46, 15, 23, 42)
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
    private val lassoFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(20, 14, 165, 233)
        style = Paint.Style.FILL
    }
    private val eraserRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(180, 239, 68, 68)
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val bitmapBlitPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    // Gesture & settle timers
    private val uiHandler = Handler(Looper.getMainLooper())
    private val settleRunnable = Runnable {
        isViewportTransforming = false
        dryCacheDirty = true
        invalidate()
        notifyViewportSettled()
    }
    private val holdToShapeRunnable = Runnable {
        if (!isDrawingStroke || !holdToShapeEnabled || heldPreviewShape != null) return@Runnable
        if (!isInkDrawTool(drawingToolInFlight) || drawingToolInFlight == PenTool.HIGHLIGHTER) return@Runnable
        val recognized = SmartInkRecognizer.recognizeHeldShape(
            points = activePoints,
            colorArgb = activeColorArgb,
            strokeWidth = activeStrokeWidth,
            opacity = activeOpacity,
            shapeFillEnabled = shapeFillEnabled
        )
        if (recognized != null) {
            heldPreviewShape = recognized
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            listener?.onSmartActionFeedback("Figura perfecta detectada (${recognized.kind.label})")
            invalidate()
        }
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
                // Never let a palm pinch interrupt an active stylus stroke
                if (drawingWithStylus) return false
                if (isDrawingStroke) {
                    val elapsed = SystemClock.uptimeMillis() - strokeDownTimeMs
                    if (elapsed < 95L && strokeMovedPx < 22f) {
                        cancelActiveStroke()
                    } else {
                        // Commit real stroke so drawn ink is NEVER lost!
                        commitActiveStroke()
                    }
                }
                multiTouchPanActive = true
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (drawingWithStylus) return false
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
                val clampedPan = clampCurrentPan(res.panX, res.panY, res.scale)
                canvasScale = res.scale
                panX = clampedPan.first
                panY = clampedPan.second
                isViewportTransforming = true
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

    /**
     * Generation-guarded page binding:
     * Only replaces `currentPage` when switching pages, resetting view, or when ViewModel
     * bumps [syncGeneration] for an external edit (undo/redo/photo/text/AI/clear).
     * Local strokes committed inside this view are NEVER overwritten by stale recompositions!
     */
    fun bindPage(page: NotePage, syncGeneration: Long, resetView: Boolean) {
        val pageChanged = page.id != currentPage.id
        val externalChange = syncGeneration != lastAppliedSyncGeneration
        if (!resetView && !pageChanged && !externalChange) {
            return
        }
        lastAppliedSyncGeneration = syncGeneration
        currentPage = page
        isViewportTransforming = false
        if (resetView || pageChanged) {
            cancelActiveStroke()
            focusedPhotoId = null
            activePhotoId = null
            listener?.onActivePhotoChanged(null)
            baseReferenceScale = ZoomController.DEFAULT_ZOOM_SCALE
            canvasScale = ZoomController.DEFAULT_ZOOM_SCALE
            panX = 0f
            panY = 0f
            selectedIds.clear()
            activeLassoBoundsWorld = null
            listener?.onSelectionChanged(0, false)
            emitZoomChanged()
            scheduleSettle(100L)
        } else {
            recomputeBaseReferenceScale()
            if (activePhotoId != null && currentPage.photos.none { it.id == activePhotoId }) {
                activePhotoId = null
                listener?.onActivePhotoChanged(null)
            }
        }
        dryCacheDirty = true
        invalidate()
    }

    fun setNeighborPages(prev: NotePage?, next: NotePage?, pageIndex: Int, pageCount: Int) {
        val changed = prevPage?.id != prev?.id ||
            nextPage?.id != next?.id ||
            prevPage?.updatedCompareSize() != prev?.updatedCompareSize() ||
            nextPage?.updatedCompareSize() != next?.updatedCompareSize() ||
            currentPageIndex != pageIndex ||
            totalPageCount != pageCount
        if (changed) {
            prevPage = prev
            nextPage = next
            currentPageIndex = pageIndex
            totalPageCount = pageCount
            dryCacheDirty = true
            invalidate()
        }
    }

    private fun NotePage.updatedCompareSize(): Int =
        strokes.size * 31 + shapes.size * 17 + textBoxes.size * 13 + photos.size * 7

    fun clearActivePhoto() {
        if (activePhotoId != null) {
            activePhotoId = null
            photoDragMode = PhotoDragMode.NONE
            dryCacheDirty = true
            listener?.onActivePhotoChanged(null)
            invalidate()
        }
    }

    fun getActivePhoto(): PhotoElement? = currentPage.photos.firstOrNull { it.id == activePhotoId }

    fun setDeskBackgroundColor(colorArgb: Int) {
        if (deskBackgroundColor != colorArgb) {
            deskBackgroundColor = colorArgb
            dryCacheDirty = true
            invalidate()
        }
    }

    fun setPdfBitmaps(baseBitmap: Bitmap?, tileBitmap: Bitmap?, tileWorldRect: RectF?) {
        if (pdfBaseBitmap !== baseBitmap || pdfTileBitmap !== tileBitmap || pdfTileWorldRect != tileWorldRect) {
            pdfBaseBitmap = baseBitmap
            pdfTileBitmap = tileBitmap
            pdfTileWorldRect = tileWorldRect
            dryCacheDirty = true
            invalidate()
        }
    }

    fun setPhotoBitmapProvider(provider: (PhotoElement) -> Bitmap?) {
        photoBitmapProvider = provider
    }

    fun updateToolConfig(
        tool: PenTool,
        colorArgb: Long,
        strokeWidth: Float,
        opacity: Float,
        eraserWidth: Float,
        shapeKind: ShapeKind,
        handwritingEnabled: Boolean,
        stylusOnly: Boolean,
        captureMode: Boolean,
        stabilizationLevel: Float,
        holdToShapeEnabled: Boolean,
        scribbleToEraseEnabled: Boolean,
        autoStraightHighlighter: Boolean,
        eraseHighlighterOnly: Boolean,
        shapeFillEnabled: Boolean,
        scribbleSensitivity: ScribbleSensitivity = ScribbleSensitivity.LOW,
        autoDeselectEraser: Boolean = false
    ) {
        val toolChanged = activeTool != tool
        activeTool = tool
        activeColorArgb = colorArgb
        activeStrokeWidth = strokeWidth.coerceIn(0.5f, 64f)
        activeOpacity = opacity.coerceIn(0.15f, 1.0f)
        activeEraserWidth = eraserWidth.coerceIn(10f, 90f)
        activeShapeKind = shapeKind
        isHandwritingEnabled = handwritingEnabled
        stylusOnlyMode = stylusOnly
        isCaptureMode = captureMode
        this.stabilizationLevel = stabilizationLevel.coerceIn(0f, 1f)
        this.holdToShapeEnabled = holdToShapeEnabled
        this.scribbleToEraseEnabled = scribbleToEraseEnabled
        this.autoStraightHighlighter = autoStraightHighlighter
        this.eraseHighlighterOnly = eraseHighlighterOnly
        this.autoDeselectEraser = autoDeselectEraser
        this.shapeFillEnabled = shapeFillEnabled
        this.scribbleSensitivity = scribbleSensitivity

        if (toolChanged && tool != PenTool.LASSO && (selectedIds.isNotEmpty() || activeLassoBoundsWorld != null)) {
            selectedIds.clear()
            activeLassoBoundsWorld = null
            listener?.onSelectionChanged(0, false)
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
        val clampedPan = clampCurrentPan(panX, panY, canvasScale)
        panX = clampedPan.first
        panY = clampedPan.second
        isViewportTransforming = true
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
        isViewportTransforming = false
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
        isViewportTransforming = false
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
        activeLassoBoundsWorld = null
        listener?.onSelectionChanged(0, false)
        currentPage = updated
        isViewportTransforming = false
        dryCacheDirty = true
        listener?.onPageMutated(updated, pushUndo = true)
        invalidate()
    }

    fun clearSelection() {
        if (selectedIds.isNotEmpty() || activeLassoBoundsWorld != null) {
            selectedIds.clear()
            activeLassoBoundsWorld = null
            listener?.onSelectionChanged(0, false)
            dryCacheDirty = true
            invalidate()
        }
    }

    fun captureActiveLassoRegion(): Boolean {
        val raw = activeLassoBoundsWorld ?: return false
        val rect = if (isInfiniteCurrentPage()) {
            RectF(raw)
        } else {
            RectF(
                raw.left.coerceIn(0f, currentPage.width),
                raw.top.coerceIn(0f, currentPage.height),
                raw.right.coerceIn(0f, currentPage.width),
                raw.bottom.coerceIn(0f, currentPage.height)
            )
        }
        if (rect.width() < 16f || rect.height() < 16f) return false
        clearSelection()
        listener?.onRegionCaptured(rect)
        return true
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
    // Hardware-Accelerated Dual-Layer Rendering
    // -------------------------------------------------------------------------

    private fun isInfiniteCurrentPage(): Boolean =
        currentPage.isInfiniteBoard || currentPage.paperSize.isInfinite

    private fun canStackNeighbors(): Boolean =
        !isInfiniteCurrentPage() && focusedPhotoId == null

    private fun clampCurrentPan(
        candidatePanX: Float,
        candidatePanY: Float,
        scale: Float = canvasScale
    ): Pair<Float, Float> = ZoomController.clampPan(
        panX = candidatePanX,
        panY = candidatePanY,
        scale = scale,
        pageWidth = currentPage.width,
        pageHeight = currentPage.height,
        viewportWidth = width.toFloat(),
        viewportHeight = height.toFloat(),
        isInfiniteBoard = isInfiniteCurrentPage(),
        allowScrollPrev = canStackNeighbors() && prevPage != null && !prevPage!!.isInfiniteBoard && !prevPage!!.paperSize.isInfinite,
        allowScrollNext = canStackNeighbors() && nextPage != null && !nextPage!!.isInfiniteBoard && !nextPage!!.paperSize.isInfinite,
        prevPageHeight = prevPage?.height ?: currentPage.height,
        nextPageHeight = nextPage?.height ?: currentPage.height
    )

    private fun maybeSwitchPageOnVerticalScroll() {
        if (isDrawingStroke || photoDragMode != PhotoDragMode.NONE || !canStackNeighbors() || width <= 0 || height <= 0) {
            return
        }
        val centerWorldY = screenToWorld(width / 2f, height / 2f).y
        val gap = ZoomController.PAGE_STACK_GAP_UNITS

        val np = nextPage
        if (np != null && !np.isInfiniteBoard && !np.paperSize.isInfinite &&
            centerWorldY > currentPage.height + gap * 0.5f
        ) {
            val targetLocalY = centerWorldY - (currentPage.height + gap)
            val ppuNext = ZoomController.computePageFitScale(
                np.width, np.height, width.toFloat(), height.toFloat()
            ) * canvasScale
            prevPage = currentPage
            currentPage = np
            nextPage = null
            activePhotoId = null
            listener?.onActivePhotoChanged(null)
            panY = (np.height / 2f - targetLocalY) * ppuNext
            dryCacheDirty = true
            listener?.onScrollToAdjacentPage(+1)
            return
        }

        val pp = prevPage
        if (pp != null && !pp.isInfiniteBoard && !pp.paperSize.isInfinite &&
            centerWorldY < -gap * 0.5f
        ) {
            val targetLocalY = centerWorldY + gap + pp.height
            val ppuPrev = ZoomController.computePageFitScale(
                pp.width, pp.height, width.toFloat(), height.toFloat()
            ) * canvasScale
            nextPage = currentPage
            currentPage = pp
            prevPage = null
            activePhotoId = null
            listener?.onActivePhotoChanged(null)
            panY = (pp.height / 2f - targetLocalY) * ppuPrev
            dryCacheDirty = true
            listener?.onScrollToAdjacentPage(-1)
        }
    }

    private fun rebuildDryCache() {
        if (width <= 0 || height <= 0) return
        val bmp = dryCacheBitmap ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            dryCacheBitmap = it
        }
        val cacheCanvas = Canvas(bmp)
        cacheCanvas.drawColor(deskBackgroundColor)
        val visRect = getCurrentVisibleWorldRect()

        cacheCanvas.save()
        applyWorldTransform(cacheCanvas, canvasScale, panX, panY)

        if (isInfiniteCurrentPage()) {
            // Unbounded infinite whiteboard with viewport-tiled template lines
            PaperRenderer.drawPageBackground(
                canvas = cacheCanvas,
                page = currentPage,
                pdfBaseBitmap = null,
                visibleWorldRect = visRect
            )
            PaperRenderer.drawPageElements(
                canvas = cacheCanvas,
                page = currentPage,
                photoProvider = photoBitmapProvider,
                selectedIds = selectedIds,
                focusedPhotoId = focusedPhotoId,
                activePhotoId = activePhotoId,
                currentScale = canvasScale
            )
        } else {
            val shadowOffset = 8f / canvasScale.coerceAtLeast(1f)
            val gap = ZoomController.PAGE_STACK_GAP_UNITS

            // Render previous stacked page above when scrolled near the top edge
            val prev = prevPage
            if (canStackNeighbors() && prev != null && !prev.isInfiniteBoard && !prev.paperSize.isInfinite && visRect.top < 0f) {
                val ox = (currentPage.width - prev.width) / 2f
                val oy = -gap - prev.height
                cacheCanvas.save()
                cacheCanvas.translate(ox, oy)
                cacheCanvas.drawRect(shadowOffset, shadowOffset, prev.width + shadowOffset, prev.height + shadowOffset, paperShadowPaint)
                PaperRenderer.drawPageBackground(cacheCanvas, prev)
                PaperRenderer.drawPageElements(cacheCanvas, prev, photoBitmapProvider)
                cacheCanvas.restore()
            }

            // Active page
            cacheCanvas.drawRect(
                shadowOffset,
                shadowOffset,
                currentPage.width + shadowOffset,
                currentPage.height + shadowOffset,
                paperShadowPaint
            )
            PaperRenderer.drawPageBackground(
                canvas = cacheCanvas,
                page = currentPage,
                pdfBaseBitmap = pdfBaseBitmap
            )
            val tile = pdfTileBitmap
            val tileRect = pdfTileWorldRect
            if (tile != null && !tile.isRecycled && tileRect != null && currentPage.pdfPageIndex != null) {
                cacheCanvas.drawBitmap(tile, null, tileRect, bitmapBlitPaint)
            }
            PaperRenderer.drawPageElements(
                canvas = cacheCanvas,
                page = currentPage,
                photoProvider = photoBitmapProvider,
                selectedIds = selectedIds,
                focusedPhotoId = focusedPhotoId,
                activePhotoId = activePhotoId,
                currentScale = canvasScale
            )

            // Render next stacked page below when scrolled near the bottom edge
            val next = nextPage
            if (canStackNeighbors() && next != null && !next.isInfiniteBoard && !next.paperSize.isInfinite && visRect.bottom > currentPage.height) {
                val ox = (currentPage.width - next.width) / 2f
                val oy = currentPage.height + gap
                cacheCanvas.save()
                cacheCanvas.translate(ox, oy)
                cacheCanvas.drawRect(shadowOffset, shadowOffset, next.width + shadowOffset, next.height + shadowOffset, paperShadowPaint)
                PaperRenderer.drawPageBackground(cacheCanvas, next)
                PaperRenderer.drawPageElements(cacheCanvas, next, photoBitmapProvider)
                cacheCanvas.restore()
            }
        }

        cacheCanvas.restore()

        cachedScale = canvasScale
        cachedPanX = panX
        cachedPanY = panY
        dryCacheDirty = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        if ((dryCacheDirty || dryCacheBitmap == null) && !isViewportTransforming) {
            rebuildDryCache()
        }

        val cache = dryCacheBitmap
        if (cache != null && !cache.isRecycled) {
            val cacheMatchesViewport = abs(canvasScale - cachedScale) <= 0.001f &&
                abs(panX - cachedPanX) <= 0.5f &&
                abs(panY - cachedPanY) <= 0.5f
            if (cacheMatchesViewport) {
                canvas.drawBitmap(cache, 0f, 0f, null)
            } else {
                canvas.drawColor(deskBackgroundColor)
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

        val previewShape = heldPreviewShape
        if (previewShape != null) {
            PaperRenderer.drawShape(canvas, previewShape)
        } else if (isDrawingStroke && activePoints.isNotEmpty()) {
            val predicted = if (drawingWithStylus) computePredictedWorldPoint() else null
            PaperRenderer.drawPoints(
                canvas = canvas,
                points = activePoints,
                tool = drawingToolInFlight,
                colorArgb = activeColorArgb.toInt(),
                baseWidth = activeStrokeWidth,
                opacity = activeOpacity,
                isHighlighter = drawingToolInFlight == PenTool.HIGHLIGHTER,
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
                    strokeWidth = activeStrokeWidth,
                    opacity = activeOpacity,
                    filled = shapeFillEnabled && activeShapeKind.isClosedFillable,
                    fillAlpha = activeShapeKind.preferredFillAlpha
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
        } else if (activeTool == PenTool.LASSO) {
            activeLassoBoundsWorld?.let { bounds ->
                val radius = 8f / canvasScale.coerceAtLeast(0.5f)
                lassoPaint.strokeWidth = 3f / canvasScale.coerceAtLeast(0.5f)
                canvas.drawRoundRect(bounds, radius, radius, lassoFillPaint)
                canvas.drawRoundRect(bounds, radius, radius, lassoPaint)
            }
        }

        eraserCursorWorld?.let { pt ->
            val r = activeEraserWidth
            eraserRingPaint.color = if (eraseHighlighterOnly) {
                Color.argb(190, 245, 158, 11)
            } else {
                Color.argb(180, 239, 68, 68)
            }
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
        if (last != null && hypot((wp.x - last.x).toDouble(), (wp.y - last.y).toDouble()) > 120.0) {
            return null
        }
        return StrokePoint(wp.x, wp.y, pressure = p)
    }

    private fun isInkDrawTool(tool: PenTool): Boolean = when (tool) {
        PenTool.FOUNTAIN_PEN,
        PenTool.BALLPOINT_PEN,
        PenTool.CALLIGRAPHY_PEN,
        PenTool.BRUSH_PEN,
        PenTool.PENCIL,
        PenTool.HIGHLIGHTER -> true
        else -> false
    }

    private fun isStylusToolType(toolType: Int): Boolean =
        toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER

    // -------------------------------------------------------------------------
    // Bulletproof Multi-Pointer Touch & Stylus Dispatch
    // -------------------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isCaptureMode) {
            return handleCaptureTouch(event)
        }

        val action = event.actionMasked
        val actionIdx = event.actionIndex
        val actionPointerId = event.getPointerId(actionIdx)
        val actionToolType = event.getToolType(actionIdx)

        // 0. Continue active direct photo move/resize gesture cleanly
        if (photoDragMode != PhotoDragMode.NONE && photoDragPointerId != MotionEvent.INVALID_POINTER_ID) {
            when (action) {
                MotionEvent.ACTION_MOVE -> {
                    val idx = event.findPointerIndex(photoDragPointerId)
                    if (idx >= 0) updatePhotoDrag(event.getX(idx), event.getY(idx))
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> finishPhotoDrag()
                MotionEvent.ACTION_POINTER_UP -> {
                    if (actionPointerId == photoDragPointerId) finishPhotoDrag()
                }
            }
            return true
        }

        // 0b. Direct handle grab on the currently selected photo (works even while a pen tool is active!)
        if ((action == MotionEvent.ACTION_DOWN) && activePhotoId != null && !isDrawingStroke) {
            val wp = screenToWorld(event.getX(actionIdx), event.getY(actionIdx))
            val handleHit = hitTestActivePhotoHandle(wp.x, wp.y)
            if (handleHit != null) {
                beginPhotoDrag(handleHit.first, handleHit.second, wp, actionPointerId)
                return true
            }
        }

        // 1. PRIORITY: If a STYLUS or HARDWARE ERASER touches down (even if a palm landed first!),
        //    immediately lock drawingPointerId to the stylus and ignore all palm fingers!
        if (isHandwritingEnabled && (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) &&
            isStylusToolType(actionToolType)
        ) {
            requestUnbufferedDispatch(event)
            multiTouchPanActive = false
            drawingWithStylus = true
            drawingPointerId = actionPointerId
            val isHwEraser = actionToolType == MotionEvent.TOOL_TYPE_ERASER ||
                (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
            drawingToolInFlight = if (isHwEraser) PenTool.ERASER_STROKE else activeTool
            runCatching { predictor?.record(event) }
            startPointerToolAction(event, actionIdx, drawingToolInFlight)
            return true
        }

        // 2. While a stylus stroke is active, track ONLY drawingPointerId (palm touches ignored!)
        if (drawingWithStylus && drawingPointerId != MotionEvent.INVALID_POINTER_ID) {
            when (action) {
                MotionEvent.ACTION_MOVE -> {
                    val idx = event.findPointerIndex(drawingPointerId)
                    if (idx >= 0) {
                        runCatching { predictor?.record(event) }
                        movePointerToolAction(event, idx, drawingToolInFlight)
                    }
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (actionPointerId == drawingPointerId) {
                        val idx = event.findPointerIndex(drawingPointerId).takeIf { it >= 0 } ?: actionIdx
                        finishPointerToolAction(event, idx, drawingToolInFlight)
                        releaseDrawingPointer()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val idx = event.findPointerIndex(drawingPointerId).takeIf { it >= 0 } ?: 0
                    finishPointerToolAction(event, idx, drawingToolInFlight)
                    releaseDrawingPointer()
                }
                MotionEvent.ACTION_CANCEL -> {
                    cancelActiveStroke()
                    releaseDrawingPointer()
                }
            }
            return true
        }

        // 3. No active stylus stroke: allow 2-finger pinch-zoom & pan cleanly
        scaleDetector.onTouchEvent(event)

        if (action == MotionEvent.ACTION_POINTER_DOWN && event.pointerCount >= 2 && !drawingWithStylus) {
            if (isDrawingStroke) {
                val elapsed = SystemClock.uptimeMillis() - strokeDownTimeMs
                if (elapsed < 95L && strokeMovedPx < 22f) {
                    cancelActiveStroke()
                } else {
                    commitActiveStroke()
                }
                releaseDrawingPointer()
            }
            multiTouchPanActive = true
            eraserCursorWorld = null
            lastTouchX = (event.getX(0) + event.getX(1)) / 2f
            lastTouchY = (event.getY(0) + event.getY(1)) / 2f
            return true
        }

        if (action == MotionEvent.ACTION_MOVE && event.pointerCount >= 2 && !scaleDetector.isInProgress) {
            val midX = (event.getX(0) + event.getX(1)) / 2f
            val midY = (event.getY(0) + event.getY(1)) / 2f
            val dx = midX - lastTouchX
            val dy = midY - lastTouchY
            val clamped = clampCurrentPan(panX + dx, panY + dy)
            panX = clamped.first
            panY = clamped.second
            lastTouchX = midX
            lastTouchY = midY
            isViewportTransforming = true
            maybeSwitchPageOnVerticalScroll()
            scheduleSettle()
            invalidate()
            return true
        }

        // Read / Pan mode OR finger in stylus-only mode
        if (!isHandwritingEnabled || stylusOnlyMode || multiTouchPanActive) {
            return handleReadPanTouch(event)
        }

        // 4. Finger writing/tool mode (single pointer tracked safely by ID)
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                drawingWithStylus = false
                drawingPointerId = actionPointerId
                drawingToolInFlight = activeTool
                startPointerToolAction(event, actionIdx, drawingToolInFlight)
            }
            MotionEvent.ACTION_MOVE -> {
                val idx = event.findPointerIndex(drawingPointerId)
                if (idx >= 0) {
                    movePointerToolAction(event, idx, drawingToolInFlight)
                }
            }
            MotionEvent.ACTION_UP -> {
                val idx = event.findPointerIndex(drawingPointerId).takeIf { it >= 0 } ?: 0
                finishPointerToolAction(event, idx, drawingToolInFlight)
                releaseDrawingPointer()
                multiTouchPanActive = false
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (actionPointerId == drawingPointerId) {
                    finishPointerToolAction(event, actionIdx, drawingToolInFlight)
                    releaseDrawingPointer()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelActiveStroke()
                eraserCursorWorld = null
                releaseDrawingPointer()
                multiTouchPanActive = false
            }
        }
        return true
    }

    private fun releaseDrawingPointer() {
        drawingPointerId = MotionEvent.INVALID_POINTER_ID
        drawingWithStylus = false
    }

    private fun startPointerToolAction(event: MotionEvent, idx: Int, tool: PenTool) {
        when {
            isInkDrawTool(tool) -> beginInkStroke(event, idx, tool)
            tool == PenTool.ERASER_STROKE || tool == PenTool.ERASER_AREA -> beginEraser(event, idx, tool == PenTool.ERASER_STROKE)
            tool == PenTool.SHAPES -> beginShape(event, idx)
            tool == PenTool.LASSO -> beginLasso(event, idx)
            tool == PenTool.LASER_POINTER -> addLaserAt(event.getX(idx), event.getY(idx))
            else -> Unit
        }
    }

    private fun movePointerToolAction(event: MotionEvent, idx: Int, tool: PenTool) {
        when {
            isInkDrawTool(tool) -> extendInkStroke(event, idx)
            tool == PenTool.ERASER_STROKE || tool == PenTool.ERASER_AREA -> moveEraser(event, idx, tool == PenTool.ERASER_STROKE)
            tool == PenTool.SHAPES -> {
                shapeCurrent = screenToWorld(event.getX(idx), event.getY(idx))
                invalidate()
            }
            tool == PenTool.LASSO -> moveLasso(event, idx)
            tool == PenTool.LASER_POINTER -> addLaserAt(event.getX(idx), event.getY(idx))
            else -> Unit
        }
    }

    private fun finishPointerToolAction(event: MotionEvent, idx: Int, tool: PenTool) {
        when {
            isInkDrawTool(tool) -> commitActiveStroke()
            tool == PenTool.ERASER_STROKE || tool == PenTool.ERASER_AREA -> {
                eraserCursorWorld = null
                invalidate()
                val uiToolIsEraser = activeTool == PenTool.ERASER_STROKE || activeTool == PenTool.ERASER_AREA
                if (autoDeselectEraser && uiToolIsEraser) {
                    listener?.onEraserGestureFinished()
                }
            }
            tool == PenTool.SHAPES -> finishShape(event, idx)
            tool == PenTool.LASSO -> finishLasso(event, idx)
            tool == PenTool.TEXT_BOX -> {
                val wp = screenToWorld(event.getX(idx), event.getY(idx))
                val existing = findTextBoxAt(wp.x, wp.y)
                val tx = existing?.x ?: if (isInfiniteCurrentPage()) wp.x else wp.x.coerceIn(24f, (currentPage.width - 260f).coerceAtLeast(24f))
                val ty = existing?.y ?: if (isInfiniteCurrentPage()) wp.y else wp.y.coerceIn(24f, (currentPage.height - 120f).coerceAtLeast(24f))
                listener?.onRequestTextBoxAt(tx, ty, existing)
            }
            else -> Unit
        }
    }

    // -------------------------------------------------------------------------
    // Ink Drawing + Stabilization + Hold-to-Shape + Scribble-to-Erase
    // -------------------------------------------------------------------------

    private fun beginInkStroke(event: MotionEvent, idx: Int, tool: PenTool) {
        uiHandler.removeCallbacks(holdToShapeRunnable)
        heldPreviewShape = null
        activePoints.clear()
        strokeDownTimeMs = SystemClock.uptimeMillis()
        strokeDownScreenX = event.getX(idx)
        strokeDownScreenY = event.getY(idx)
        holdAnchorScreenX = strokeDownScreenX
        holdAnchorScreenY = strokeDownScreenY
        strokeMovedPx = 0f
        isDrawingStroke = true

        val wp = screenToWorld(strokeDownScreenX, strokeDownScreenY)
        val firstPt = StrokePoint(
            x = wp.x,
            y = wp.y,
            pressure = event.getPressure(idx).coerceIn(0.15f, 1.0f),
            timestampDeltaMs = 0
        )
        lastLiveWorldPoint = firstPt
        activePoints.add(firstPt)
        invalidate()
    }

    private fun extendInkStroke(event: MotionEvent, idx: Int) {
        if (!isDrawingStroke) return
        val now = SystemClock.uptimeMillis()

        // If Hold-to-Shape already snapped, allow adjusting line/arrow/shape endpoint seamlessly
        val preview = heldPreviewShape
        if (preview != null) {
            val wp = screenToWorld(event.getX(idx), event.getY(idx))
            if (preview.kind == ShapeKind.LINE || preview.kind == ShapeKind.ARROW) {
                heldPreviewShape = preview.copy(endX = wp.x, endY = wp.y)
                invalidate()
            }
            return
        }

        // Read historical batched samples strictly for pointer index [idx] (NEVER hardcoded 0!)
        for (h in 0 until event.historySize) {
            val hx = event.getHistoricalX(idx, h)
            val hy = event.getHistoricalY(idx, h)
            val hwp = screenToWorld(hx, hy)
            val dt = (event.getHistoricalEventTime(h) - strokeDownTimeMs).toInt().coerceAtLeast(0)
            val rawPt = StrokePoint(
                x = hwp.x,
                y = hwp.y,
                pressure = event.getHistoricalPressure(idx, h).coerceIn(0.15f, 1.0f),
                timestampDeltaMs = dt
            )
            val stabilized = SmartInkRecognizer.stabilizeLivePoint(lastLiveWorldPoint, rawPt, stabilizationLevel)
            lastLiveWorldPoint = stabilized
            activePoints.add(stabilized)
        }

        val sx = event.getX(idx)
        val sy = event.getY(idx)
        strokeMovedPx = max(strokeMovedPx, hypot((sx - strokeDownScreenX).toDouble(), (sy - strokeDownScreenY).toDouble()).toFloat())

        val wp = screenToWorld(sx, sy)
        val dt = (now - strokeDownTimeMs).toInt().coerceAtLeast(0)
        val rawPt = StrokePoint(
            x = wp.x,
            y = wp.y,
            pressure = event.getPressure(idx).coerceIn(0.15f, 1.0f),
            timestampDeltaMs = dt
        )
        val stabilized = SmartInkRecognizer.stabilizeLivePoint(lastLiveWorldPoint, rawPt, stabilizationLevel)
        lastLiveWorldPoint = stabilized
        activePoints.add(stabilized)

        // Reset Hold-to-Shape countdown while the tip moves beyond density-aware jitter threshold
        if (holdToShapeEnabled && drawingToolInFlight != PenTool.HIGHLIGHTER) {
            val holdJitterPx = max(16f, 8f * resources.displayMetrics.density)
            val movedFromAnchor = hypot((sx - holdAnchorScreenX).toDouble(), (sy - holdAnchorScreenY).toDouble()).toFloat()
            if (movedFromAnchor > holdJitterPx) {
                holdAnchorScreenX = sx
                holdAnchorScreenY = sy
                uiHandler.removeCallbacks(holdToShapeRunnable)
                uiHandler.postDelayed(holdToShapeRunnable, 420L)
            }
        }

        invalidate()
    }

    private fun commitActiveStroke() {
        uiHandler.removeCallbacks(holdToShapeRunnable)
        val snappedShape = heldPreviewShape
        heldPreviewShape = null

        if (snappedShape != null) {
            val updated = currentPage.copy(shapes = currentPage.shapes + snappedShape)
            currentPage = updated
            isViewportTransforming = false
            dryCacheDirty = true
            listener?.onPageMutated(updated, pushUndo = true)
            isDrawingStroke = false
            activePoints.clear()
            lastLiveWorldPoint = null
            invalidate()
            return
        }

        if (!isDrawingStroke || activePoints.isEmpty()) {
            isDrawingStroke = false
            return
        }

        val rawPoints = activePoints.toList()
        isDrawingStroke = false
        activePoints.clear()
        lastLiveWorldPoint = null

        // Check Scribble-to-Erase gesture before committing ink!
        if (scribbleToEraseEnabled && drawingToolInFlight != PenTool.HIGHLIGHTER) {
            val hitIds = SmartInkRecognizer.detectScribbleEraseTargets(
                scribblePoints = rawPoints,
                existingStrokes = currentPage.strokes,
                eraseHighlighterOnly = eraseHighlighterOnly,
                sensitivity = scribbleSensitivity
            )
            if (hitIds.isNotEmpty()) {
                val updated = currentPage.copy(
                    strokes = currentPage.strokes.filterNot { hitIds.contains(it.id) }
                )
                currentPage = updated
                isViewportTransforming = false
                dryCacheDirty = true
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                listener?.onSmartActionFeedback("Borrado con tachón (${hitIds.size} trazo(s)) · usa Deshacer si fue un error")
                listener?.onPageMutated(updated, pushUndo = true)
                invalidate()
                return
            }
        }

        // Apply post-stroke smoothing & optional highlighter auto-straightening
        val finalPoints = if (drawingToolInFlight == PenTool.HIGHLIGHTER && autoStraightHighlighter) {
            SmartInkRecognizer.straightenHighlighterIfStraight(rawPoints)
        } else {
            SmartInkRecognizer.smoothStrokePoints(rawPoints, stabilizationLevel)
        }

        val stroke = InkStroke(
            tool = drawingToolInFlight,
            colorArgb = activeColorArgb,
            baseWidth = activeStrokeWidth,
            opacity = activeOpacity,
            isHighlighter = drawingToolInFlight == PenTool.HIGHLIGHTER,
            points = finalPoints
        )
        val updated = currentPage.copy(strokes = currentPage.strokes + stroke)
        currentPage = updated
        // Always clear transform flag and mark dry cache dirty so ink stays visible immediately!
        isViewportTransforming = false
        dryCacheDirty = true
        listener?.onPageMutated(updated, pushUndo = true)
        invalidate()
    }

    private fun cancelActiveStroke() {
        uiHandler.removeCallbacks(holdToShapeRunnable)
        heldPreviewShape = null
        isDrawingStroke = false
        activePoints.clear()
        lastLiveWorldPoint = null
        invalidate()
    }

    // -------------------------------------------------------------------------
    // Eraser, Shapes, Lasso, Read/Pan, Region Capture & Laser
    // -------------------------------------------------------------------------

    private fun beginEraser(event: MotionEvent, idx: Int, wholeStroke: Boolean) {
        val wp = screenToWorld(event.getX(idx), event.getY(idx))
        eraserPushedUndo = false
        eraserCursorWorld = wp
        performErase(wp.x, wp.y, activeEraserWidth, wholeStroke)
        invalidate()
    }

    private fun moveEraser(event: MotionEvent, idx: Int, wholeStroke: Boolean) {
        val wp = screenToWorld(event.getX(idx), event.getY(idx))
        eraserCursorWorld = wp
        performErase(wp.x, wp.y, activeEraserWidth, wholeStroke)
        invalidate()
    }

    private fun performErase(wx: Float, wy: Float, radius: Float, wholeStroke: Boolean) {
        var changed = false
        val newStrokes = mutableListOf<InkStroke>()
        for (stroke in currentPage.strokes) {
            val isHl = stroke.isHighlighter || stroke.tool == PenTool.HIGHLIGHTER
            if (eraseHighlighterOnly && !isHl) {
                newStrokes.add(stroke)
                continue
            }
            val hit = stroke.points.any {
                hypot((it.x - wx).toDouble(), (it.y - wy).toDouble()) <= radius + stroke.baseWidth * 0.5f
            }
            if (!hit) {
                newStrokes.add(stroke)
                continue
            }
            changed = true
            if (!wholeStroke) {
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
        val newShapes = if (wholeStroke && !eraseHighlighterOnly) {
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
            isViewportTransforming = false
            dryCacheDirty = true
            listener?.onPageMutated(updated, pushUndo = !eraserPushedUndo)
            eraserPushedUndo = true
        }
    }

    private fun beginShape(event: MotionEvent, idx: Int) {
        val wp = screenToWorld(event.getX(idx), event.getY(idx))
        shapeStart = wp
        shapeCurrent = wp
        invalidate()
    }

    private fun finishShape(event: MotionEvent, idx: Int) {
        val start = shapeStart
        val wp = screenToWorld(event.getX(idx), event.getY(idx))
        if (start != null && hypot((wp.x - start.x).toDouble(), (wp.y - start.y).toDouble()) >= 12.0) {
            val shape = ShapeElement(
                kind = activeShapeKind,
                startX = start.x,
                startY = start.y,
                endX = wp.x,
                endY = wp.y,
                colorArgb = activeColorArgb,
                strokeWidth = activeStrokeWidth,
                opacity = activeOpacity,
                filled = shapeFillEnabled && activeShapeKind.isClosedFillable,
                fillAlpha = activeShapeKind.preferredFillAlpha
            )
            val updated = currentPage.copy(shapes = currentPage.shapes + shape)
            currentPage = updated
            isViewportTransforming = false
            dryCacheDirty = true
            listener?.onPageMutated(updated, pushUndo = true)
        }
        shapeStart = null
        shapeCurrent = null
        invalidate()
    }

    private fun beginLasso(event: MotionEvent, idx: Int) {
        val wp = screenToWorld(event.getX(idx), event.getY(idx))
        if (selectedIds.isNotEmpty() &&
            (activeLassoBoundsWorld?.contains(wp.x, wp.y) == true || isPointNearSelection(wp.x, wp.y))
        ) {
            isDraggingSelection = true
            lastDragWorldX = wp.x
            lastDragWorldY = wp.y
        } else {
            selectedIds.clear()
            activeLassoBoundsWorld = null
            listener?.onSelectionChanged(0, false)
            lassoPathPoints.clear()
            lassoPathPoints.add(wp)
            dryCacheDirty = true
        }
        invalidate()
    }

    private fun moveLasso(event: MotionEvent, idx: Int) {
        val wp = screenToWorld(event.getX(idx), event.getY(idx))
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

    private fun finishLasso(event: MotionEvent, idx: Int) {
        val wp = screenToWorld(event.getX(idx), event.getY(idx))
        if (isDraggingSelection) {
            isDraggingSelection = false
            isViewportTransforming = false
            dryCacheDirty = true
            listener?.onPageMutated(currentPage, pushUndo = true)
        } else if (lassoPathPoints.size >= 3) {
            val minX = lassoPathPoints.minOf { it.x }
            val maxX = lassoPathPoints.maxOf { it.x }
            val minY = lassoPathPoints.minOf { it.y }
            val maxY = lassoPathPoints.maxOf { it.y }
            val bounds = RectF(minX, minY, maxX, maxY)
            lassoPathPoints.clear()
            if (bounds.width() >= 16f && bounds.height() >= 16f) {
                activeLassoBoundsWorld = bounds
                selectedIds.clear()
                currentPage.strokes.forEach { s ->
                    if (s.points.any { bounds.contains(it.x, it.y) }) selectedIds.add(s.id)
                }
                currentPage.shapes.forEach { sh ->
                    val shapeRect = RectF(
                        min(sh.startX, sh.endX),
                        min(sh.startY, sh.endY),
                        max(sh.startX, sh.endX),
                        max(sh.startY, sh.endY)
                    )
                    if (bounds.contains(sh.startX, sh.startY) ||
                        bounds.contains(sh.endX, sh.endY) ||
                        RectF.intersects(bounds, shapeRect)
                    ) {
                        selectedIds.add(sh.id)
                    }
                }
                currentPage.textBoxes.forEach { tb ->
                    val tbRect = RectF(tb.x, tb.y, tb.x + tb.width, tb.y + 120f)
                    if (RectF.intersects(bounds, tbRect)) selectedIds.add(tb.id)
                }
                currentPage.photos.forEach { ph ->
                    val r = RectF(ph.x, ph.y, ph.x + ph.width, ph.y + ph.height)
                    if (RectF.intersects(bounds, r)) selectedIds.add(ph.id)
                }
                isViewportTransforming = false
                dryCacheDirty = true
                listener?.onSelectionChanged(selectedIds.size, true)
            } else {
                activeLassoBoundsWorld = null
                selectedIds.clear()
                listener?.onSelectionChanged(0, false)
                handleLassoTap(wp)
            }
        } else {
            lassoPathPoints.clear()
            activeLassoBoundsWorld = null
            selectedIds.clear()
            listener?.onSelectionChanged(0, false)
            handleLassoTap(wp)
        }
        invalidate()
    }

    private fun handleLassoTap(wp: PointF) {
        val hitPhoto = findPhotoAt(wp.x, wp.y)
        if (hitPhoto != null) {
            activePhotoId = hitPhoto.id
            dryCacheDirty = true
            listener?.onActivePhotoChanged(hitPhoto)
            listener?.onPhotoTapped(hitPhoto)
        } else if (activePhotoId != null) {
            activePhotoId = null
            dryCacheDirty = true
            listener?.onActivePhotoChanged(null)
        }
    }

    private fun addLaserAt(sx: Float, sy: Float) {
        val wp = screenToWorld(sx, sy)
        laserTrail.add(LaserPoint(wp.x, wp.y, SystemClock.uptimeMillis()))
        uiHandler.removeCallbacks(laserFadeRunnable)
        uiHandler.post(laserFadeRunnable)
        invalidate()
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
                    val rect = if (isInfiniteCurrentPage()) {
                        RectF(min(s.x, e.x), min(s.y, e.y), max(s.x, e.x), max(s.y, e.y))
                    } else {
                        RectF(
                            min(s.x, e.x).coerceIn(0f, currentPage.width),
                            min(s.y, e.y).coerceIn(0f, currentPage.height),
                            max(s.x, e.x).coerceIn(0f, currentPage.width),
                            max(s.y, e.y).coerceIn(0f, currentPage.height)
                        )
                    }
                    if (rect.width() >= 20f && rect.height() >= 20f) {
                        listener?.onRegionCaptured(rect)
                    }
                }
            }
        }
        return true
    }

    private fun handleReadPanTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val wp = screenToWorld(event.x, event.y)
                val handleHit = hitTestActivePhotoHandle(wp.x, wp.y)
                if (handleHit != null) {
                    beginPhotoDrag(handleHit.first, handleHit.second, wp, event.getPointerId(0))
                    return true
                }
                val bodyPhoto = findPhotoAt(wp.x, wp.y)
                if (bodyPhoto != null && !multiTouchPanActive && focusedPhotoId == null) {
                    activePhotoId = bodyPhoto.id
                    dryCacheDirty = true
                    listener?.onActivePhotoChanged(bodyPhoto)
                    beginPhotoDrag(bodyPhoto, PhotoDragMode.MOVE, wp, event.getPointerId(0))
                    invalidate()
                    return true
                }
                activePanPointerId = event.getPointerId(0)
                lastTouchX = event.x
                lastTouchY = event.y
                readDownX = event.x
                readDownY = event.y
                readMoved = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount == 1 && !scaleDetector.isInProgress) {
                    val idx = event.findPointerIndex(activePanPointerId)
                    if (idx >= 0) {
                        val x = event.getX(idx)
                        val y = event.getY(idx)
                        if (hypot((x - readDownX).toDouble(), (y - readDownY).toDouble()) > 12.0) {
                            readMoved = true
                        }
                        val dx = x - lastTouchX
                        val dy = y - lastTouchY
                        val clamped = clampCurrentPan(panX + dx, panY + dy)
                        panX = clamped.first
                        panY = clamped.second
                        lastTouchX = x
                        lastTouchY = y
                        isViewportTransforming = true
                        maybeSwitchPageOnVerticalScroll()
                        scheduleSettle()
                        invalidate()
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (event.actionMasked == MotionEvent.ACTION_UP && !readMoved && !multiTouchPanActive) {
                    val wp = screenToWorld(event.x, event.y)
                    val hitPhoto = findPhotoAt(wp.x, wp.y)
                    if (hitPhoto != null) {
                        activePhotoId = hitPhoto.id
                        dryCacheDirty = true
                        listener?.onActivePhotoChanged(hitPhoto)
                        listener?.onPhotoTapped(hitPhoto)
                    } else {
                        if (activePhotoId != null) {
                            activePhotoId = null
                            dryCacheDirty = true
                            listener?.onActivePhotoChanged(null)
                        }
                        val hitTb = findTextBoxAt(wp.x, wp.y)
                        if (hitTb != null) {
                            listener?.onRequestTextBoxAt(hitTb.x, hitTb.y, hitTb)
                        }
                    }
                }
                multiTouchPanActive = false
                activePanPointerId = MotionEvent.INVALID_POINTER_ID
            }
        }
        return true
    }

    private fun hitTestActivePhotoHandle(wx: Float, wy: Float): Pair<PhotoElement, PhotoDragMode>? {
        val photo = currentPage.photos.firstOrNull { it.id == activePhotoId } ?: return null
        val inv = 1f / canvasScale.coerceAtLeast(0.5f)
        val r = 24f * inv
        val left = photo.x
        val top = photo.y
        val right = photo.x + photo.width
        val bottom = photo.y + photo.height
        val cx = (left + right) * 0.5f

        return when {
            hypot((wx - left).toDouble(), (wy - top).toDouble()) <= r -> photo to PhotoDragMode.RESIZE_TL
            hypot((wx - right).toDouble(), (wy - top).toDouble()) <= r -> photo to PhotoDragMode.RESIZE_TR
            hypot((wx - left).toDouble(), (wy - bottom).toDouble()) <= r -> photo to PhotoDragMode.RESIZE_BL
            hypot((wx - right).toDouble(), (wy - bottom).toDouble()) <= r -> photo to PhotoDragMode.RESIZE_BR
            abs(wx - cx) <= 30f * inv && abs(wy - (top - 18f * inv)) <= 22f * inv -> photo to PhotoDragMode.MOVE
            else -> null
        }
    }

    private fun beginPhotoDrag(photo: PhotoElement, mode: PhotoDragMode, wp: PointF, pointerId: Int) {
        activePhotoId = photo.id
        photoDragMode = mode
        photoDragPointerId = pointerId
        photoDragStartWorld.set(wp.x, wp.y)
        photoInitialRect.set(photo.x, photo.y, photo.x + photo.width, photo.y + photo.height)
        photoMovedDuringDrag = false
        isViewportTransforming = false
        dryCacheDirty = true
        invalidate()
    }

    private fun updatePhotoDrag(sx: Float, sy: Float) {
        val id = activePhotoId ?: return
        val wp = screenToWorld(sx, sy)
        val dx = wp.x - photoDragStartWorld.x
        val dy = wp.y - photoDragStartWorld.y
        if (hypot(dx.toDouble(), dy.toDouble()) > 3.0) photoMovedDuringDrag = true

        var l = photoInitialRect.left
        var t = photoInitialRect.top
        var r = photoInitialRect.right
        var b = photoInitialRect.bottom
        val minW = 80f
        val minH = 60f

        when (photoDragMode) {
            PhotoDragMode.MOVE -> { l += dx; r += dx; t += dy; b += dy }
            PhotoDragMode.RESIZE_TL -> { l = min(l + dx, r - minW); t = min(t + dy, b - minH) }
            PhotoDragMode.RESIZE_TR -> { r = max(r + dx, l + minW); t = min(t + dy, b - minH) }
            PhotoDragMode.RESIZE_BL -> { l = min(l + dx, r - minW); b = max(b + dy, t + minH) }
            PhotoDragMode.RESIZE_BR -> { r = max(r + dx, l + minW); b = max(b + dy, t + minH) }
            PhotoDragMode.NONE -> return
        }

        if (!isInfiniteCurrentPage() && photoDragMode == PhotoDragMode.MOVE) {
            val w = r - l
            val h = b - t
            l = l.coerceIn(-currentPage.width * 0.25f, currentPage.width * 1.25f - w)
            t = t.coerceIn(-currentPage.height * 0.25f, currentPage.height * 1.25f - h)
            r = l + w
            b = t + h
        }

        currentPage = currentPage.copy(
            photos = currentPage.photos.map { ph ->
                if (ph.id == id) ph.copy(x = l, y = t, width = (r - l).coerceAtLeast(minW), height = (b - t).coerceAtLeast(minH))
                else ph
            }
        )
        dryCacheDirty = true
        invalidate()
    }

    private fun finishPhotoDrag() {
        val active = getActivePhoto()
        val moved = photoMovedDuringDrag
        photoDragMode = PhotoDragMode.NONE
        photoDragPointerId = MotionEvent.INVALID_POINTER_ID
        photoMovedDuringDrag = false
        isViewportTransforming = false
        dryCacheDirty = true
        if (moved) {
            listener?.onPageMutated(currentPage, pushUndo = true)
        }
        listener?.onActivePhotoChanged(active)
        invalidate()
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
        activeLassoBoundsWorld?.offset(dx, dy)
        currentPage = currentPage.copy(
            strokes = currentPage.strokes.map { s ->
                if (selectedIds.contains(s.id)) s.copy(points = s.points.map { it.copy(x = it.x + dx, y = it.y + dy) }) else s
            },
            shapes = currentPage.shapes.map { sh ->
                if (selectedIds.contains(sh.id)) sh.copy(
                    startX = sh.startX + dx, startY = sh.startY + dy,
                    midX = sh.midX?.plus(dx), midY = sh.midY?.plus(dy),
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
        return hypot((px - (x1 + t * dx)).toDouble(), (py - (y1 + t * dy)).toDouble()).toFloat()
    }
}

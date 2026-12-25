package com.inknotes.tablet.canvas

import com.inknotes.tablet.model.PhotoElement
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure zoom mathematics enforcing the strict 950% maximum writing zoom rule.
 *
 * - Page mode: `canvasScale = 1.0f` represents 100% page fit in the viewport,
 *   and writing zoom is strictly clamped to `[0.50f, 9.50f]` (50%–950%).
 * - Focused photo mode: `basePhotoFitScale` is the canvas scale where the photo's
 *   total bounds fill the viewport (`100% del tamaño total de la foto`), and writing
 *   zoom is strictly clamped to `[basePhotoFitScale * 0.50f, basePhotoFitScale * 9.50f]`,
 *   allowing ultra-precise annotation up to exactly **950% del tamaño total de la foto**.
 */
object ZoomController {
    const val MIN_ZOOM_SCALE = 0.50f
    const val DEFAULT_ZOOM_SCALE = 1.00f
    const val MAX_WRITING_ZOOM_SCALE = 9.50f
    const val MAX_WRITING_ZOOM_PERCENT = 950

    /**
     * Computes the scale multiplier relative to the base page-fit transform at which
     * [photo] occupies 100% of the viewport (fitting entirely inside width and height).
     */
    fun computePhotoFitScale(
        photo: PhotoElement,
        pageWidth: Float,
        pageHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        marginFactor: Float = 0.96f
    ): Float {
        if (photo.width <= 0f || photo.height <= 0f || viewportWidth <= 0f || viewportHeight <= 0f) {
            return DEFAULT_ZOOM_SCALE
        }
        val basePageScale = computePageFitScale(pageWidth, pageHeight, viewportWidth, viewportHeight)
        val targetFitScale = min(
            (viewportWidth * marginFactor) / photo.width,
            (viewportHeight * marginFactor) / photo.height
        )
        return (targetFitScale / basePageScale).coerceAtLeast(0.1f)
    }

    /**
     * Computes the pixel-per-page-unit scale that fits the full logical page in the viewport.
     */
    fun computePageFitScale(
        pageWidth: Float,
        pageHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        paddingPx: Float = 24f
    ): Float {
        if (pageWidth <= 0f || pageHeight <= 0f || viewportWidth <= 0f || viewportHeight <= 0f) {
            return 1f
        }
        val availW = (viewportWidth - paddingPx * 2f).coerceAtLeast(1f)
        val availH = (viewportHeight - paddingPx * 2f).coerceAtLeast(1f)
        return min(availW / pageWidth, availH / pageHeight)
    }

    fun minAllowedScale(baseReferenceScale: Float = DEFAULT_ZOOM_SCALE): Float {
        val ref = baseReferenceScale.coerceAtLeast(0.1f)
        return ref * MIN_ZOOM_SCALE
    }

    fun maxAllowedScale(baseReferenceScale: Float = DEFAULT_ZOOM_SCALE): Float {
        val ref = baseReferenceScale.coerceAtLeast(0.1f)
        return ref * MAX_WRITING_ZOOM_SCALE
    }

    /**
     * Clamps [candidateScale] strictly between 50% and 950% of [baseReferenceScale].
     */
    fun clampZoomScale(
        candidateScale: Float,
        baseReferenceScale: Float = DEFAULT_ZOOM_SCALE
    ): Float {
        val minScale = minAllowedScale(baseReferenceScale)
        val maxScale = maxAllowedScale(baseReferenceScale)
        if (!candidateScale.isFinite()) return baseReferenceScale.coerceIn(minScale, maxScale)
        return candidateScale.coerceIn(minScale, maxScale)
    }

    /**
     * Converts a raw canvas zoom scale into a display percentage in `[50, 950]`
     * relative to [baseReferenceScale] (page fit or focused photo fit).
     */
    fun toDisplayPercent(
        canvasScale: Float,
        baseReferenceScale: Float = DEFAULT_ZOOM_SCALE
    ): Int {
        val ref = baseReferenceScale.coerceAtLeast(0.1f)
        val clamped = clampZoomScale(canvasScale, ref)
        return ((clamped / ref) * 100f).roundToInt().coerceIn(50, MAX_WRITING_ZOOM_PERCENT)
    }

    /**
     * Converts a target percentage (`50..950`) back to a canvas zoom scale relative
     * to [baseReferenceScale].
     */
    fun scaleFromPercent(
        percent: Int,
        baseReferenceScale: Float = DEFAULT_ZOOM_SCALE
    ): Float {
        val ref = baseReferenceScale.coerceAtLeast(0.1f)
        val clampedPercent = percent.coerceIn(50, MAX_WRITING_ZOOM_PERCENT)
        return ref * (clampedPercent / 100f)
    }

    data class ZoomPanResult(
        val scale: Float,
        val panX: Float,
        val panY: Float
    )

    /**
     * Zooms smoothly around a gesture centroid `(focusX, focusY)` in viewport coordinates,
     * keeping the logical content point under the fingers anchored while strictly clamping
     * zoom to the 50%–950% range.
     */
    fun zoomAroundCentroid(
        currentScale: Float,
        currentPanX: Float,
        currentPanY: Float,
        scaleFactor: Float,
        focusX: Float,
        focusY: Float,
        viewportCenterX: Float,
        viewportCenterY: Float,
        baseReferenceScale: Float = DEFAULT_ZOOM_SCALE
    ): ZoomPanResult {
        val newScale = clampZoomScale(currentScale * scaleFactor, baseReferenceScale)
        val actualFactor = if (currentScale > 0f) newScale / currentScale else 1f
        val relX = focusX - viewportCenterX
        val relY = focusY - viewportCenterY
        val newPanX = relX - (relX - currentPanX) * actualFactor
        val newPanY = relY - (relY - currentPanY) * actualFactor
        return ZoomPanResult(scale = newScale, panX = newPanX, panY = newPanY)
    }

    /**
     * Computes the exact scale and pan offsets to center [photo] at 100% of its total size
     * inside the viewport.
     */
    fun centerOnPhotoAt100(
        photo: PhotoElement,
        pageWidth: Float,
        pageHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): ZoomPanResult {
        val basePageScale = computePageFitScale(pageWidth, pageHeight, viewportWidth, viewportHeight)
        val fitScale = computePhotoFitScale(photo, pageWidth, pageHeight, viewportWidth, viewportHeight)
        val effectivePxPerUnit = basePageScale * fitScale
        val photoCenterX = photo.x + photo.width / 2f
        val photoCenterY = photo.y + photo.height / 2f
        val pageCenterX = pageWidth / 2f
        val pageCenterY = pageHeight / 2f
        val panX = (pageCenterX - photoCenterX) * effectivePxPerUnit
        val panY = (pageCenterY - photoCenterY) * effectivePxPerUnit
        return ZoomPanResult(scale = fitScale, panX = panX, panY = panY)
    }

    /**
     * Clamps pan offsets so the page cannot be accidentally lost completely off-screen.
     */
    fun clampPan(
        panX: Float,
        panY: Float,
        scale: Float,
        pageWidth: Float,
        pageHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): Pair<Float, Float> {
        val basePageScale = computePageFitScale(pageWidth, pageHeight, viewportWidth, viewportHeight)
        val halfRenderedW = (pageWidth * basePageScale * scale) / 2f
        val halfRenderedH = (pageHeight * basePageScale * scale) / 2f
        val maxPanX = (halfRenderedW + viewportWidth * 0.25f).coerceAtLeast(viewportWidth * 0.35f)
        val maxPanY = (halfRenderedH + viewportHeight * 0.25f).coerceAtLeast(viewportHeight * 0.35f)
        return panX.coerceIn(-maxPanX, maxPanX) to panY.coerceIn(-maxPanY, maxPanY)
    }
}

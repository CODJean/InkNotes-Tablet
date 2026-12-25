package com.inknotes.tablet

import com.inknotes.tablet.canvas.ZoomController
import com.inknotes.tablet.model.InkStroke
import com.inknotes.tablet.model.NotePage
import com.inknotes.tablet.model.PageOrientation
import com.inknotes.tablet.model.PaperSize
import com.inknotes.tablet.model.PhotoElement
import com.inknotes.tablet.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomControllerTest {

    @Test
    fun maxWritingZoomIsStrictly950Percent() {
        assertEquals(9.50f, ZoomController.MAX_WRITING_ZOOM_SCALE, 0.0001f)
        assertEquals(950, ZoomController.MAX_WRITING_ZOOM_PERCENT)
    }

    @Test
    fun pageZoomClampsBetween50And950Percent() {
        assertEquals(0.50f, ZoomController.clampZoomScale(0.10f), 0.0001f)
        assertEquals(9.50f, ZoomController.clampZoomScale(15.0f), 0.0001f)
        assertEquals(9.50f, ZoomController.clampZoomScale(9.51f), 0.0001f)
        assertEquals(4.25f, ZoomController.clampZoomScale(4.25f), 0.0001f)
        assertEquals(950, ZoomController.toDisplayPercent(12.0f))
        assertEquals(50, ZoomController.toDisplayPercent(0.2f))
    }

    @Test
    fun focusedPhotoZoomCapsAtExactly950PercentOfPhotoTotalSize() {
        val photo = PhotoElement(
            assetFileName = "foto.jpg",
            x = 250f,
            y = 300f,
            width = 500f,
            height = 400f
        )
        val fitScale = ZoomController.computePhotoFitScale(
            photo = photo,
            pageWidth = 1000f,
            pageHeight = 1414f,
            viewportWidth = 1280f,
            viewportHeight = 800f
        )
        assertTrue("Expected fitScale > 1 for smaller photo, got $fitScale", fitScale > 1f)

        // At 100% of focused photo
        assertEquals(100, ZoomController.toDisplayPercent(fitScale, fitScale))

        // Attempting 1200% of photo total size must clamp strictly to 950% (fitScale * 9.50f)
        val clampedMax = ZoomController.clampZoomScale(fitScale * 12.0f, fitScale)
        assertEquals(fitScale * 9.50f, clampedMax, 0.001f)
        assertEquals(950, ZoomController.toDisplayPercent(clampedMax, fitScale))
        assertEquals(950, ZoomController.toDisplayPercent(fitScale * 9.51f, fitScale))

        // Round-trip percent -> scale -> percent
        val scaleFor950 = ZoomController.scaleFromPercent(950, fitScale)
        assertEquals(fitScale * 9.50f, scaleFor950, 0.001f)
        assertEquals(950, ZoomController.toDisplayPercent(scaleFor950, fitScale))
    }

    @Test
    fun zoomAroundCentroidRespects950CapAndHandlesNonFinite() {
        val result = ZoomController.zoomAroundCentroid(
            currentScale = 8.0f,
            currentPanX = 50f,
            currentPanY = -20f,
            scaleFactor = 2.0f, // would reach 16.0x (1600%)
            focusX = 640f,
            focusY = 400f,
            viewportCenterX = 640f,
            viewportCenterY = 400f
        )
        assertEquals(9.50f, result.scale, 0.0001f)
        assertEquals(1.0f, ZoomController.clampZoomScale(Float.NaN), 0.0001f)
    }

    @Test
    fun paperSizesInfiniteBoardAndVerticalScrollBoundsWork() {
        val (a4w, a4h) = PaperSize.A4.dimensionsFor(PageOrientation.PORTRAIT)
        val (a4lw, a4lh) = PaperSize.A4.dimensionsFor(PageOrientation.LANDSCAPE)
        assertTrue(a4w < a4h && a4lw > a4lh)
        val (sqW, sqH) = PaperSize.SQUARE.dimensionsFor(PageOrientation.LANDSCAPE)
        assertEquals(sqW, sqH, 0.01f)

        // Infinite board permits vast panning while still clamping max zoom to 950%
        val (ipx, ipy) = ZoomController.clampPan(
            panX = 25000f, panY = -40000f, scale = 1.0f,
            pageWidth = 1600f, pageHeight = 1200f,
            viewportWidth = 1280f, viewportHeight = 800f,
            isInfiniteBoard = true
        )
        assertEquals(25000f, ipx, 0.1f)
        assertEquals(-40000f, ipy, 0.1f)
        assertEquals(9.50f, ZoomController.clampZoomScale(15f), 0.0001f)

        // Finite page with scrollNext extends negative panY beyond single-page clamp
        val (_, singleMin) = ZoomController.clampPan(
            panX = 0f, panY = -10000f, scale = 1.0f,
            pageWidth = 1000f, pageHeight = 1414f,
            viewportWidth = 1280f, viewportHeight = 800f,
            allowScrollNext = false
        )
        val (_, scrollMin) = ZoomController.clampPan(
            panX = 0f, panY = -10000f, scale = 1.0f,
            pageWidth = 1000f, pageHeight = 1414f,
            viewportWidth = 1280f, viewportHeight = 800f,
            allowScrollNext = true
        )
        assertTrue("Expected scrollMin ($scrollMin) < singleMin ($singleMin)", scrollMin < singleMin)

        // Infinite whiteboard content bounds wrap strokes and photos with padding
        val page = NotePage(
            pageNumber = 1,
            paperSize = PaperSize.INFINITE_BOARD,
            isInfiniteBoard = true,
            strokes = listOf(InkStroke(points = listOf(StrokePoint(-300f, -200f), StrokePoint(500f, 700f))))
        )
        val bounds = ZoomController.computeInfiniteContentBounds(page, minPadding = 80f)
        val l = bounds.first.first
        val t = bounds.first.second
        val r = bounds.second.first
        val b = bounds.second.second
        assertTrue(l < -300f && t < -200f && r > 500f && b > 700f)
    }
}

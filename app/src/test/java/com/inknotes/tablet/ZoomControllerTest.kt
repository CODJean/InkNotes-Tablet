package com.inknotes.tablet

import com.inknotes.tablet.canvas.ZoomController
import com.inknotes.tablet.model.PhotoElement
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
}

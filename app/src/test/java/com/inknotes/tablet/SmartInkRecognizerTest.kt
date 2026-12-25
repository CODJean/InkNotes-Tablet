package com.inknotes.tablet

import com.inknotes.tablet.canvas.SmartInkRecognizer
import com.inknotes.tablet.model.InkStroke
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.ScribbleSensitivity
import com.inknotes.tablet.model.ShapeKind
import com.inknotes.tablet.model.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class SmartInkRecognizerTest {

    @Test
    fun recognizesStraightLineCircleRectangleAndTriangleOnHold() {
        // 1. Wobbly horizontal line -> ShapeKind.LINE
        val linePts = (0..12).map { i ->
            StrokePoint(x = 100f + i * 25f, y = 200f + (if (i % 2 == 0) 3f else -3f))
        }
        val line = SmartInkRecognizer.recognizeHeldShape(linePts, 0xFF111827, 4f)
        assertNotNull(line)
        assertEquals(ShapeKind.LINE, line!!.kind)

        // 2. Hand-drawn circle loop -> ShapeKind.OVAL
        val circlePts = (0..32).map { i ->
            val a = (2.0 * PI * i) / 32.0
            val r = 100.0 + (if (i % 3 == 0) 4.0 else -3.0)
            StrokePoint((300.0 + r * cos(a)).toFloat(), (300.0 + r * sin(a)).toFloat())
        }
        val circle = SmartInkRecognizer.recognizeHeldShape(circlePts, 0xFF1B4FD8, 4f)
        assertNotNull(circle)
        assertEquals(ShapeKind.OVAL, circle!!.kind)

        // 3. Hand-drawn rectangle loop -> ShapeKind.RECTANGLE
        val rectPts = buildList {
            for (i in 0..8) add(StrokePoint(100f + i * 25f, 100f))
            for (i in 1..6) add(StrokePoint(300f, 100f + i * 25f))
            for (i in 1..8) add(StrokePoint(300f - i * 25f, 250f))
            for (i in 1..6) add(StrokePoint(100f, 250f - i * 25f))
        }
        val rect = SmartInkRecognizer.recognizeHeldShape(rectPts, 0xFF059669, 4f)
        assertNotNull(rect)
        assertEquals(ShapeKind.RECTANGLE, rect!!.kind)
        assertTrue(rect.filled)
        assertEquals(0.11f, rect.fillAlpha, 0.001f)

        // 3b. With shapeFillEnabled = false and 0.5pt hairline stroke
        val thinRect = SmartInkRecognizer.recognizeHeldShape(
            rectPts,
            0xFF111827,
            0.5f,
            shapeFillEnabled = false
        )
        assertNotNull(thinRect)
        assertEquals(ShapeKind.RECTANGLE, thinRect!!.kind)
        assertFalse(thinRect.filled)
        assertEquals(0.5f, thinRect.strokeWidth, 0.001f)

        // 4. Hand-drawn triangle loop -> ShapeKind.TRIANGLE
        val triPts = buildList {
            for (i in 0..6) add(StrokePoint(200f + i * 16f, 100f + i * 25f))
            for (i in 1..12) add(StrokePoint(296f - i * 16f, 250f))
            for (i in 1..6) add(StrokePoint(104f + i * 16f, 250f - i * 25f))
        }
        val tri = SmartInkRecognizer.recognizeHeldShape(triPts, 0xFFDC2626, 4f)
        assertNotNull(tri)
        assertEquals(ShapeKind.TRIANGLE, tri!!.kind)
        assertTrue(tri.filled)
        assertEquals(0.11f, tri.fillAlpha, 0.001f)
    }

    @Test
    fun scribbleToEraseDeletesTargetedStrokesAndRespectsHighlighterOnlyMode() {
        val penStroke = InkStroke(
            id = "pen_1",
            tool = PenTool.FOUNTAIN_PEN,
            colorArgb = 0xFF111827,
            baseWidth = 4f,
            points = listOf(StrokePoint(100f, 200f), StrokePoint(260f, 200f))
        )
        val hlStroke = InkStroke(
            id = "hl_1",
            tool = PenTool.HIGHLIGHTER,
            colorArgb = 0xFFFDE047,
            baseWidth = 24f,
            isHighlighter = true,
            points = listOf(StrokePoint(100f, 200f), StrokePoint(260f, 200f))
        )

        // Aggressive zig-zag scribble back and forth over y=200
        val scribble = (0..18).map { i ->
            StrokePoint(
                x = if (i % 2 == 0) 95f else 265f,
                y = 185f + (i * 2f)
            )
        }

        val allHit = SmartInkRecognizer.detectScribbleEraseTargets(
            scribblePoints = scribble,
            existingStrokes = listOf(penStroke, hlStroke),
            eraseHighlighterOnly = false
        )
        assertTrue(allHit.contains("pen_1"))
        assertTrue(allHit.contains("hl_1"))

        val hlOnlyHit = SmartInkRecognizer.detectScribbleEraseTargets(
            scribblePoints = scribble,
            existingStrokes = listOf(penStroke, hlStroke),
            eraseHighlighterOnly = true
        )
        assertEquals(setOf("hl_1"), hlOnlyHit)

        // Normal progressive wavy writing must NOT trigger scribble-to-erase
        val normalWriting = (0..18).map { i ->
            StrokePoint(x = 100f + i * 20f, y = 200f + (if (i % 2 == 0) 10f else -10f))
        }
        val falsePos = SmartInkRecognizer.detectScribbleEraseTargets(
            scribblePoints = normalWriting,
            existingStrokes = listOf(penStroke),
            eraseHighlighterOnly = false
        )
        assertTrue("Normal progressive writing should never erase strokes", falsePos.isEmpty())
    }

    private fun polyline(vararg corners: Pair<Float, Float>, stepsPerSegment: Int = 6): List<StrokePoint> =
        buildList {
            add(StrokePoint(corners[0].first, corners[0].second))
            for (c in 1 until corners.size) {
                val (x0, y0) = corners[c - 1]
                val (x1, y1) = corners[c]
                for (s in 1..stepsPerSegment) {
                    val t = s / stepsPerSegment.toFloat()
                    add(StrokePoint(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t))
                }
            }
        }

    @Test
    fun zigZagHandwritingNextToExistingLettersIsNeverTreatedAsScribble() {
        // Existing letter "l" (vertical stroke)
        val letterL = InkStroke(
            id = "letter_l",
            tool = PenTool.FOUNTAIN_PEN,
            baseWidth = 4f,
            points = polyline(90f to 100f, 90f to 160f)
        )
        // Narrow handwritten "m"/"w" style zig-zag written right next to it (old detector erased it!)
        val narrowM = polyline(
            100f to 160f, 100f to 100f, 110f to 160f, 115f to 100f,
            125f to 160f, 130f to 100f, 130f to 160f
        )
        ScribbleSensitivity.entries.forEach { level ->
            val hits = SmartInkRecognizer.detectScribbleEraseTargets(
                scribblePoints = narrowM,
                existingStrokes = listOf(letterL),
                sensitivity = level
            )
            assertTrue("Writing next to a letter must not erase it ($level)", hits.isEmpty())
        }
    }

    @Test
    fun shortScribbleOnlyErasesWithHighSensitivity() {
        val target = InkStroke(
            id = "word",
            tool = PenTool.FOUNTAIN_PEN,
            baseWidth = 4f,
            points = polyline(100f to 200f, 260f to 200f)
        )
        // Only 4 passes (3 reversals) over the word
        val shortScribble = polyline(
            95f to 190f, 265f to 195f, 95f to 200f, 265f to 205f, 95f to 210f,
            stepsPerSegment = 8
        )
        val strict = SmartInkRecognizer.detectScribbleEraseTargets(
            shortScribble, listOf(target), sensitivity = ScribbleSensitivity.LOW
        )
        assertTrue("Strict default must ignore short zig-zags", strict.isEmpty())
        val high = SmartInkRecognizer.detectScribbleEraseTargets(
            shortScribble, listOf(target), sensitivity = ScribbleSensitivity.HIGH
        )
        assertEquals(setOf("word"), high)

        // Slow gesture (> 3.2 s) is never a scribble in strict mode
        val slow = (0..18).map { i ->
            StrokePoint(x = if (i % 2 == 0) 95f else 265f, y = 185f + i * 2f, timestampDeltaMs = i * 300)
        }
        assertTrue(
            SmartInkRecognizer.detectScribbleEraseTargets(slow, listOf(target)).isEmpty()
        )
    }

    @Test
    fun cursiveTallHolaNeverTriggersScribbleEraseAcrossAllSensitivities() {
        val existingNearby = InkStroke(
            id = "prev_hola",
            tool = PenTool.FOUNTAIN_PEN,
            baseWidth = 3f,
            points = polyline(100f to 210f, 160f to 210f, 160f to 160f)
        )
        // Tall single-stroke cursive "hola" (height > width: x in [105, 162], y in [100, 220])
        val cursiveHola = polyline(
            // tall 'h' ascender loop
            108f to 215f, 108f to 105f, 118f to 100f, 122f to 112f, 110f to 215f,
            // arch of 'h'
            116f to 180f, 126f to 180f, 126f to 215f,
            // 'o' loop
            132f to 215f, 138f to 185f, 132f to 185f, 132f to 215f,
            // tall 'l' loop
            142f to 215f, 144f to 102f, 152f to 100f, 146f to 215f,
            // 'a' finish
            154f to 215f, 162f to 188f, 154f to 188f, 160f to 218f,
            stepsPerSegment = 4
        )
        ScribbleSensitivity.entries.forEach { level ->
            val hits = SmartInkRecognizer.detectScribbleEraseTargets(
                scribblePoints = cursiveHola,
                existingStrokes = listOf(existingNearby),
                sensitivity = level
            )
            assertTrue("Cursive tall 'hola' must NOT erase nearby strokes ($level)", hits.isEmpty())
        }
    }

    @Test
    fun diagonalWristScribbleErasesWordInDefaultSensitivity() {
        val targetWord = InkStroke(
            id = "hola_word",
            tool = PenTool.FOUNTAIN_PEN,
            baseWidth = 3f,
            points = polyline(100f to 200f, 220f to 200f)
        )
        // Diagonal right-handed wrist scrub moving left-to-right across the word (7 passes)
        val diagScribble = polyline(
            90f to 160f, 145f to 240f,
            105f to 160f, 165f to 240f,
            125f to 160f, 185f to 240f,
            145f to 160f, 205f to 240f,
            165f to 160f, 225f to 240f,
            stepsPerSegment = 5
        )
        val hits = SmartInkRecognizer.detectScribbleEraseTargets(
            scribblePoints = diagScribble,
            existingStrokes = listOf(targetWord),
            sensitivity = ScribbleSensitivity.LOW
        )
        assertEquals(setOf("hola_word"), hits)
    }

    @Test
    fun horizontalLoopingScribbleErasesAndClosedRectOrLoopsDoNot() {
        val targetWord = InkStroke(
            id = "hola_word",
            tool = PenTool.FOUNTAIN_PEN,
            baseWidth = 3f,
            points = polyline(100f to 200f, 240f to 200f)
        )
        val hlWord = InkStroke(
            id = "hl_word",
            tool = PenTool.HIGHLIGHTER,
            baseWidth = 24f,
            isHighlighter = true,
            points = polyline(100f to 200f, 240f to 200f)
        )
        val horizScribble = polyline(
            95f to 190f, 245f to 194f,
            95f to 199f, 245f to 203f,
            95f to 207f, 245f to 211f,
            stepsPerSegment = 6
        )
        assertEquals(
            setOf("hola_word", "hl_word"),
            SmartInkRecognizer.detectScribbleEraseTargets(
                horizScribble, listOf(targetWord, hlWord), sensitivity = ScribbleSensitivity.LOW
            )
        )
        assertEquals(
            setOf("hl_word"),
            SmartInkRecognizer.detectScribbleEraseTargets(
                horizScribble, listOf(targetWord, hlWord),
                eraseHighlighterOnly = true, sensitivity = ScribbleSensitivity.LOW
            )
        )

        // Freehand closed rectangle around word must NOT erase it
        val closedRect = polyline(
            85f to 170f, 255f to 170f, 255f to 230f, 85f to 230f, 85f to 170f,
            stepsPerSegment = 6
        )
        assertTrue(
            SmartInkRecognizer.detectScribbleEraseTargets(
                closedRect, listOf(targetWord), sensitivity = ScribbleSensitivity.HIGH
            ).isEmpty()
        )

        // 2-loop cursive flourish ("ee") must NOT erase it
        val twoLoops = polyline(
            100f to 215f, 130f to 175f, 120f to 175f, 115f to 215f,
            165f to 215f, 195f to 175f, 185f to 175f, 180f to 215f,
            stepsPerSegment = 4
        )
        assertTrue(
            SmartInkRecognizer.detectScribbleEraseTargets(
                twoLoops, listOf(targetWord), sensitivity = ScribbleSensitivity.HIGH
            ).isEmpty()
        )
    }

    @Test
    fun smoothStrokePointsPreservesEndpointsAndReducesJitter() {
        val jittery = (0..10).map { i ->
            StrokePoint(x = i * 20f, y = 100f + if (i % 2 == 0) 10f else -10f)
        }
        val smoothed = SmartInkRecognizer.smoothStrokePoints(jittery, level = 0.8f)
        assertEquals(jittery.first().x, smoothed.first().x, 0.001f)
        assertEquals(jittery.last().x, smoothed.last().x, 0.001f)
        val rawAmp = jittery.maxOf { kotlin.math.abs(it.y - 100f) }
        val smoothAmp = smoothed.subList(1, smoothed.lastIndex).maxOf { kotlin.math.abs(it.y - 100f) }
        assertTrue("Smoothed jitter ($smoothAmp) should be lower than raw ($rawAmp)", smoothAmp < rawAmp)
    }

    @Test
    fun recognizesComplexShapesResistorDoubleArrowBlockArrowDiamondHexagonStarAndAxes() {
        // 1. IEEE Resistor zig-zag (—/\/\/\—)
        val resPts = polyline(
            100f to 200f, 140f to 200f,
            155f to 170f, 180f to 230f, 205f to 170f, 230f to 230f, 255f to 170f, 280f to 230f,
            295f to 200f, 340f to 200f,
            stepsPerSegment = 4
        )
        val resistor = SmartInkRecognizer.recognizeHeldShape(resPts, 0xFF111827, 3f)
        assertNotNull(resistor)
        assertEquals(ShapeKind.RESISTOR, resistor!!.kind)

        // 2. Double-headed arrow (<--->) drawn in one continuous stroke
        val dblPts = polyline(
            135f to 180f, 100f to 200f, 300f to 200f, 265f to 180f,
            stepsPerSegment = 5
        )
        val dblArrow = SmartInkRecognizer.recognizeHeldShape(dblPts, 0xFF2563EB, 3f)
        assertNotNull(dblArrow)
        assertEquals(ShapeKind.DOUBLE_ARROW, dblArrow!!.kind)

        // 3. Filled Block Arrow (7 vertices closed)
        val blockPts = polyline(
            100f to 180f, 240f to 180f, 240f to 145f, 320f to 200f,
            240f to 255f, 240f to 220f, 100f to 220f, 100f to 180f,
            stepsPerSegment = 4
        )
        val blockArrow = SmartInkRecognizer.recognizeHeldShape(blockPts, 0xFFEF4444, 3f, shapeFillEnabled = true)
        assertNotNull(blockArrow)
        assertEquals(ShapeKind.BLOCK_ARROW, blockArrow!!.kind)
        assertTrue(blockArrow.filled)
        assertEquals(ShapeKind.BLOCK_ARROW.preferredFillAlpha, blockArrow.fillAlpha, 0.001f)

        // 4. Diamond (rhombus)
        val diamondPts = polyline(
            200f to 100f, 300f to 200f, 200f to 300f, 100f to 200f, 200f to 100f,
            stepsPerSegment = 5
        )
        val diamond = SmartInkRecognizer.recognizeHeldShape(diamondPts, 0xFF10B981, 3f)
        assertNotNull(diamond)
        assertEquals(ShapeKind.DIAMOND, diamond!!.kind)

        // 5. Regular Hexagon
        val hexCorners = (0..6).map { i ->
            val a = (2.0 * PI * (i % 6)) / 6.0 - PI / 2.0
            (250.0 + 100.0 * cos(a)).toFloat() to (250.0 + 100.0 * sin(a)).toFloat()
        }.toTypedArray()
        val hexPts = polyline(*hexCorners, stepsPerSegment = 5)
        val hexagon = SmartInkRecognizer.recognizeHeldShape(hexPts, 0xFF7C3AED, 3f)
        assertNotNull(hexagon)
        assertEquals(ShapeKind.HEXAGON, hexagon!!.kind)

        // 6. 5-point Star
        val starCorners = (0..10).map { i ->
            val a = (PI * (i % 10)) / 5.0 - PI / 2.0
            val r = if (i % 2 == 0) 110.0 else 44.0
            (250.0 + r * cos(a)).toFloat() to (250.0 + r * sin(a)).toFloat()
        }.toTypedArray()
        val starPts = polyline(*starCorners, stepsPerSegment = 4)
        val star = SmartInkRecognizer.recognizeHeldShape(starPts, 0xFFF59E0B, 3f)
        assertNotNull(star)
        assertEquals(ShapeKind.STAR, star!!.kind)

        // 7. 2D Coordinate Axes (L shape)
        val axesPts = polyline(100f to 100f, 100f to 260f, 280f to 260f, stepsPerSegment = 6)
        val axes = SmartInkRecognizer.recognizeHeldShape(axesPts, 0xFF111827, 3f)
        assertNotNull(axes)
        assertEquals(ShapeKind.AXES_2D, axes!!.kind)
    }
}

package com.inknotes.tablet.canvas

import com.inknotes.tablet.model.InkStroke
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.model.ScribbleSensitivity
import com.inknotes.tablet.model.ShapeElement
import com.inknotes.tablet.model.ShapeKind
import com.inknotes.tablet.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

/**
 * Pure-Kotlin intelligent ink assistance engine (Samsung Notes + GoodNotes hybrid):
 * - Stroke stabilization / smoothing (preserves exact start & end points).
 * - Automatic highlighter straightening (horizontal/vertical snap).
 * - **Hold-to-Shape** recognition (line, snapped angles, arrow, circle/oval, triangle, rectangle/square).
 * - **Scribble-to-Erase** gesture detector with anti-false-positive guards.
 */
object SmartInkRecognizer {

    // -------------------------------------------------------------------------
    // 1. Stroke Stabilization & Highlighter Auto-Straighten
    // -------------------------------------------------------------------------

    fun stabilizeLivePoint(
        previous: StrokePoint?,
        raw: StrokePoint,
        level: Float
    ): StrokePoint {
        if (previous == null || level <= 0.05f) return raw
        val alpha = (1f - level.coerceIn(0f, 1f) * 0.66f).coerceIn(0.28f, 1f)
        return raw.copy(
            x = previous.x + (raw.x - previous.x) * alpha,
            y = previous.y + (raw.y - previous.y) * alpha,
            pressure = previous.pressure + (raw.pressure - previous.pressure) * 0.55f
        )
    }

    fun smoothStrokePoints(points: List<StrokePoint>, level: Float): List<StrokePoint> {
        val clamped = level.coerceIn(0f, 1f)
        if (points.size < 4 || clamped <= 0.12f) return points
        val passes = if (clamped >= 0.65f) 2 else 1
        var current = points
        val blend = 0.25f + clamped * 0.25f
        repeat(passes) {
            val out = ArrayList<StrokePoint>(current.size)
            out.add(current.first())
            for (i in 1 until current.lastIndex) {
                val p0 = current[i - 1]
                val p1 = current[i]
                val p2 = current[i + 1]
                val avgX = (p0.x + p1.x * 2f + p2.x) * 0.25f
                val avgY = (p0.y + p1.y * 2f + p2.y) * 0.25f
                out.add(
                    p1.copy(
                        x = p1.x + (avgX - p1.x) * blend,
                        y = p1.y + (avgY - p1.y) * blend
                    )
                )
            }
            out.add(current.last())
            current = out
        }
        return current
    }

    fun straightenHighlighterIfStraight(points: List<StrokePoint>): List<StrokePoint> {
        if (points.size < 3) return points
        val s = points.first()
        val e = points.last()
        val len = hypot((e.x - s.x).toDouble(), (e.y - s.y).toDouble()).toFloat()
        if (len < 30f) return points

        var maxDev = 0f
        for (pt in points) {
            val d = pointToLineDistance(pt.x, pt.y, s.x, s.y, e.x, e.y)
            if (d > maxDev) maxDev = d
        }
        if (maxDev > max(20f, len * 0.085f)) return points

        val angleDeg = Math.toDegrees(atan2((e.y - s.y).toDouble(), (e.x - s.x).toDouble()))
        val absAngle = abs(angleDeg)
        val endX: Float
        val endY: Float
        if (absAngle <= 7.5 || absAngle >= 172.5) {
            endX = e.x
            endY = s.y
        } else if (abs(absAngle - 90.0) <= 7.5) {
            endX = s.x
            endY = e.y
        } else {
            endX = e.x
            endY = e.y
        }
        val midP = points.map { it.pressure }.average().toFloat().coerceIn(0.4f, 0.9f)
        return listOf(
            s.copy(pressure = midP),
            StrokePoint((s.x + endX) * 0.5f, (s.y + endY) * 0.5f, pressure = midP),
            e.copy(x = endX, y = endY, pressure = midP)
        )
    }

    // -------------------------------------------------------------------------
    // 2. Hold-to-Shape Recognition (Basic + Arrows + Electronics + Diagrams)
    // -------------------------------------------------------------------------

    fun recognizeHeldShape(
        points: List<StrokePoint>,
        colorArgb: Long,
        strokeWidth: Float,
        opacity: Float = 1.0f,
        shapeFillEnabled: Boolean = true
    ): ShapeElement? {
        if (points.size < 4) return null
        val totalLen = polylineLength(points)
        if (totalLen < 35f) return null

        val first = points.first()
        val last = points.last()
        val endGap = dist(first.x, first.y, last.x, last.y)
        val minX = points.minOf { it.x }
        val maxX = points.maxOf { it.x }
        val minY = points.minOf { it.y }
        val maxY = points.maxOf { it.y }
        val w = (maxX - minX).coerceAtLeast(1f)
        val h = (maxY - minY).coerceAtLeast(1f)
        val diag = hypot(w.toDouble(), h.toDouble()).toFloat()

        val isClosed = endGap <= max(28f, min(totalLen * 0.27f, diag * 0.42f))

        if (!isClosed) {
            // 1. Open double-headed or single-headed arrows
            tryRecognizeDoubleOrSingleArrow(points, colorArgb, strokeWidth, opacity)?.let { return it }

            // 2. Electronic Resistor zig-zag (—/\/\/\—)
            tryRecognizeResistor(points, colorArgb, strokeWidth, opacity)?.let { return it }

            // 3. Inductor arches (—∩∩∩∩—) or Sine Wave (~)
            tryRecognizeInductorOrSine(points, colorArgb, strokeWidth, opacity)?.let { return it }

            // 4. 2D Coordinate Axes (L-shaped perpendicular legs)
            tryRecognizeAxes2D(points, minX, minY, maxX, maxY, diag, colorArgb, strokeWidth, opacity)?.let { return it }

            // 5. Open straight Line (snap angle to 0/45/90 degrees if within 6.5°)
            val chordLen = endGap.coerceAtLeast(1f)
            var maxDev = 0f
            for (pt in points) {
                maxDev = max(maxDev, pointToLineDistance(pt.x, pt.y, first.x, first.y, last.x, last.y))
            }
            if (maxDev <= max(14f, chordLen * 0.095f)) {
                val (sx, sy, ex, ey) = snapLineAngles(first.x, first.y, last.x, last.y)
                return ShapeElement(
                    kind = ShapeKind.LINE,
                    startX = sx,
                    startY = sy,
                    endX = ex,
                    endY = ey,
                    colorArgb = colorArgb,
                    strokeWidth = strokeWidth,
                    opacity = opacity,
                    filled = false,
                    fillAlpha = 0f
                )
            }
            return null
        }

        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val rx = w * 0.5f
        val ry = h * 0.5f

        // 1. Closed Star (alternating sharp outer peaks & inner valleys)
        tryRecognizeStar(points, minX, minY, maxX, maxY, cx, cy, colorArgb, strokeWidth, opacity, shapeFillEnabled)
            ?.let { return it }

        // Evaluate polygon corners (slightly finer epsilon so pentagons/hexagons/block arrows survive)
        val simplified = simplifyClosedPolygon(points, epsilon = max(12f, diag * 0.068f))

        // 2. Filled Block Arrow (6..8 corner closed arrow polygon)
        if (simplified.size in 6..8) {
            tryRecognizeBlockArrow(simplified, colorArgb, strokeWidth, opacity, shapeFillEnabled)?.let { return it }
        }

        // Evaluate Ellipse / Circle radial goodness-of-fit
        var radialErrSum = 0f
        for (pt in points) {
            val nx = (pt.x - cx) / rx
            val ny = (pt.y - cy) / ry
            val r = hypot(nx.toDouble(), ny.toDouble()).toFloat()
            radialErrSum += abs(r - 1f)
        }
        val meanRadialErr = radialErrSum / points.size

        // Evaluate bounding Rectangle edge conformity
        var rectEdgeErrSum = 0f
        for (pt in points) {
            val dEdge = min(
                min(abs(pt.x - minX), abs(maxX - pt.x)),
                min(abs(pt.y - minY), abs(maxY - pt.y))
            )
            rectEdgeErrSum += dEdge
        }
        val meanRectErrNorm = (rectEdgeErrSum / points.size) / min(w, h).coerceAtLeast(1f)

        // 3. Triangle / Right Triangle
        if (simplified.size == 3) {
            return buildSnappedTriangle(simplified, minX, minY, maxX, maxY, colorArgb, strokeWidth, opacity, shapeFillEnabled)
        }

        // 4. Pentagon / Hexagon (regular polygons)
        if (simplified.size == 6 && isRoughlyConvex(simplified) && meanRadialErr >= 0.048f) {
            return ShapeElement(
                kind = ShapeKind.HEXAGON,
                startX = minX,
                startY = minY,
                endX = maxX,
                endY = maxY,
                colorArgb = colorArgb,
                strokeWidth = strokeWidth,
                opacity = opacity,
                filled = shapeFillEnabled,
                fillAlpha = ShapeKind.HEXAGON.preferredFillAlpha
            )
        }
        if (simplified.size == 5 && isRoughlyConvex(simplified) && meanRadialErr >= 0.055f) {
            return ShapeElement(
                kind = ShapeKind.PENTAGON,
                startX = minX,
                startY = minY,
                endX = maxX,
                endY = maxY,
                colorArgb = colorArgb,
                strokeWidth = strokeWidth,
                opacity = opacity,
                filled = shapeFillEnabled,
                fillAlpha = ShapeKind.PENTAGON.preferredFillAlpha
            )
        }

        // 5. Quad classification: Diamond, Parallelogram, or Rectangle/Square
        if (simplified.size == 4) {
            val midpoints = listOf(cx to minY, maxX to cy, cx to maxY, minX to cy)
            val isDiamond = midpoints.all { (mx, my) ->
                simplified.any { dist(it.x, it.y, mx, my) <= diag * 0.24f }
            }
            if (isDiamond) {
                return ShapeElement(
                    kind = ShapeKind.DIAMOND,
                    startX = minX,
                    startY = minY,
                    endX = maxX,
                    endY = maxY,
                    colorArgb = colorArgb,
                    strokeWidth = strokeWidth,
                    opacity = opacity,
                    filled = shapeFillEnabled,
                    fillAlpha = ShapeKind.DIAMOND.preferredFillAlpha
                )
            }

            if (isParallelogram(simplified)) {
                return ShapeElement(
                    kind = ShapeKind.PARALLELOGRAM,
                    startX = minX,
                    startY = minY,
                    endX = maxX,
                    endY = maxY,
                    colorArgb = colorArgb,
                    strokeWidth = strokeWidth,
                    opacity = opacity,
                    filled = shapeFillEnabled,
                    fillAlpha = ShapeKind.PARALLELOGRAM.preferredFillAlpha
                )
            }

            if (meanRectErrNorm < 0.16f && meanRectErrNorm < meanRadialErr * 0.95f) {
                return buildSnappedRect(minX, minY, maxX, maxY, colorArgb, strokeWidth, opacity, shapeFillEnabled)
            }
        }

        if (meanRadialErr < 0.16f) {
            return buildSnappedOval(minX, minY, maxX, maxY, colorArgb, strokeWidth, opacity, shapeFillEnabled)
        }

        return when {
            simplified.size == 4 -> buildSnappedRect(minX, minY, maxX, maxY, colorArgb, strokeWidth, opacity, shapeFillEnabled)
            simplified.size == 3 -> buildSnappedTriangle(simplified, minX, minY, maxX, maxY, colorArgb, strokeWidth, opacity, shapeFillEnabled)
            meanRectErrNorm < 0.18f -> buildSnappedRect(minX, minY, maxX, maxY, colorArgb, strokeWidth, opacity, shapeFillEnabled)
            else -> buildSnappedOval(minX, minY, maxX, maxY, colorArgb, strokeWidth, opacity, shapeFillEnabled)
        }
    }

    private fun buildSnappedTriangle(
        v: List<StrokePoint>,
        minX: Float, minY: Float, maxX: Float, maxY: Float,
        colorArgb: Long, strokeWidth: Float, opacity: Float, shapeFillEnabled: Boolean
    ): ShapeElement {
        for (i in 0..2) {
            val prev = v[(i + 2) % 3]
            val curr = v[i]
            val next = v[(i + 1) % 3]
            val interiorDeg = 180.0 - turnAngleDeg(prev.x, prev.y, curr.x, curr.y, next.x, next.y)
            if (interiorDeg in 78.0..102.0) {
                val a1 = abs(Math.toDegrees(atan2((prev.y - curr.y).toDouble(), (prev.x - curr.x).toDouble())))
                val a2 = abs(Math.toDegrees(atan2((next.y - curr.y).toDouble(), (next.x - curr.x).toDouble())))
                val leg1Aligned = a1 <= 16.0 || a1 >= 164.0 || abs(a1 - 90.0) <= 16.0
                val leg2Aligned = a2 <= 16.0 || a2 >= 164.0 || abs(a2 - 90.0) <= 16.0
                if (leg1Aligned && leg2Aligned) {
                    return ShapeElement(
                        kind = ShapeKind.RIGHT_TRIANGLE,
                        startX = minX,
                        startY = minY,
                        endX = maxX,
                        endY = maxY,
                        colorArgb = colorArgb,
                        strokeWidth = strokeWidth,
                        opacity = opacity,
                        filled = shapeFillEnabled,
                        fillAlpha = ShapeKind.RIGHT_TRIANGLE.preferredFillAlpha
                    )
                }
            }
        }
        return ShapeElement(
            kind = ShapeKind.TRIANGLE,
            startX = v[0].x,
            startY = v[0].y,
            midX = v[1].x,
            midY = v[1].y,
            endX = v[2].x,
            endY = v[2].y,
            colorArgb = colorArgb,
            strokeWidth = strokeWidth,
            opacity = opacity,
            filled = shapeFillEnabled,
            fillAlpha = 0.11f
        )
    }

    private fun isRoughlyConvex(poly: List<StrokePoint>): Boolean {
        if (poly.size < 3) return false
        var pos = 0
        var neg = 0
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            val c = poly[(i + 2) % poly.size]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (cross > 1f) pos++ else if (cross < -1f) neg++
        }
        return pos == 0 || neg == 0
    }

    private fun isParallelogram(quad: List<StrokePoint>): Boolean {
        if (quad.size != 4) return false
        fun edgeAngleMod180(a: StrokePoint, b: StrokePoint): Double {
            var deg = Math.toDegrees(atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())) % 180.0
            if (deg < 0) deg += 180.0
            return deg
        }
        fun angDiff(a: Double, b: Double): Double {
            val d = abs(a - b)
            return min(d, 180.0 - d)
        }
        val a0 = edgeAngleMod180(quad[0], quad[1])
        val a1 = edgeAngleMod180(quad[1], quad[2])
        val a2 = edgeAngleMod180(quad[2], quad[3])
        val a3 = edgeAngleMod180(quad[3], quad[0])
        if (angDiff(a0, a2) > 16.0 || angDiff(a1, a3) > 16.0) return false
        val tilted0 = a0 in 15.0..72.0 || a0 in 108.0..165.0
        val tilted1 = a1 in 15.0..72.0 || a1 in 108.0..165.0
        return tilted0 || tilted1
    }

    private fun tryRecognizeStar(
        points: List<StrokePoint>,
        minX: Float, minY: Float, maxX: Float, maxY: Float,
        cx: Float, cy: Float,
        colorArgb: Long, strokeWidth: Float, opacity: Float, shapeFillEnabled: Boolean
    ): ShapeElement? {
        if (points.size < 16) return null
        val radii = FloatArray(points.size) { i -> dist(points[i].x, points[i].y, cx, cy) }
        val smooth = FloatArray(points.size) { i ->
            val p = radii[(i - 1 + radii.size) % radii.size]
            val c = radii[i]
            val n = radii[(i + 1) % radii.size]
            (p + c * 2f + n) * 0.25f
        }
        var rMin = smooth[0]
        var rMax = smooth[0]
        var minIdx = 0
        for (i in smooth.indices) {
            if (smooth[i] < rMin) { rMin = smooth[i]; minIdx = i }
            if (smooth[i] > rMax) rMax = smooth[i]
        }
        val span = rMax - rMin
        if (span < 12f || rMax < 25f) return null
        val hyst = span * 0.38f

        val peaks = mutableListOf<Float>()
        val valleys = mutableListOf<Float>()
        var seekingPeak = true
        var ext = smooth[minIdx]
        val n = smooth.size
        for (step in 1..n) {
            val v = smooth[(minIdx + step) % n]
            if (seekingPeak) {
                if (v > ext) ext = v
                else if (ext - v >= hyst) {
                    peaks.add(ext)
                    seekingPeak = false
                    ext = v
                }
            } else {
                if (v < ext) ext = v
                else if (v - ext >= hyst) {
                    valleys.add(ext)
                    seekingPeak = true
                    ext = v
                }
            }
        }
        if (peaks.size !in 4..6 || valleys.size !in 3..6) return null
        val meanOuter = peaks.average().toFloat()
        val meanInner = (listOf(rMin) + valleys).average().toFloat().coerceAtLeast(1f)
        if (meanOuter / meanInner < 1.38f) return null

        return ShapeElement(
            kind = ShapeKind.STAR,
            startX = minX,
            startY = minY,
            endX = maxX,
            endY = maxY,
            colorArgb = colorArgb,
            strokeWidth = strokeWidth,
            opacity = opacity,
            filled = shapeFillEnabled,
            fillAlpha = ShapeKind.STAR.preferredFillAlpha
        )
    }

    private fun tryRecognizeBlockArrow(
        poly: List<StrokePoint>,
        colorArgb: Long, strokeWidth: Float, opacity: Float, shapeFillEnabled: Boolean
    ): ShapeElement? {
        if (poly.size !in 6..8) return null
        // Find sharpest convex-like tip vertex (interior angle 35..105°)
        var tipIdx = -1
        var bestTipScore = Double.MAX_VALUE
        val cx = poly.map { it.x }.average().toFloat()
        val cy = poly.map { it.y }.average().toFloat()
        for (i in poly.indices) {
            val prev = poly[(i - 1 + poly.size) % poly.size]
            val curr = poly[i]
            val next = poly[(i + 1) % poly.size]
            val interior = 180.0 - turnAngleDeg(prev.x, prev.y, curr.x, curr.y, next.x, next.y)
            val dCenter = dist(curr.x, curr.y, cx, cy)
            if (interior in 35.0..105.0) {
                val score = interior - dCenter * 0.1
                if (score < bestTipScore) {
                    bestTipScore = score
                    tipIdx = i
                }
            }
        }
        if (tipIdx < 0) return null
        val tip = poly[tipIdx]

        // Opposite tail vertices are the 2 farthest from tip
        val sortedByDist = poly.filterIndexed { i, _ -> i != tipIdx }
            .sortedByDescending { dist(it.x, it.y, tip.x, tip.y) }
        val t0 = sortedByDist[0]
        val t1 = sortedByDist[1]
        val tailX = (t0.x + t1.x) * 0.5f
        val tailY = (t0.y + t1.y) * 0.5f
        val len = dist(tailX, tailY, tip.x, tip.y)
        if (len < 40f) return null

        val ux = (tip.x - tailX) / len
        val uy = (tip.y - tailY) / len
        val nx = -uy
        val ny = ux

        var headSpread = 0f
        var tailSpread = 0f
        for (v in poly) {
            val rx = v.x - tailX
            val ry = v.y - tailY
            val projU = (rx * ux + ry * uy) / len
            val perp = abs(rx * nx + ry * ny)
            if (projU in 0.42f..0.90f) headSpread = max(headSpread, perp)
            else if (projU in -0.10f..0.40f) tailSpread = max(tailSpread, perp)
        }
        if (tailSpread < 4f || headSpread / tailSpread < 1.35f) return null

        return ShapeElement(
            kind = ShapeKind.BLOCK_ARROW,
            startX = tailX,
            startY = tailY,
            endX = tip.x,
            endY = tip.y,
            colorArgb = colorArgb,
            strokeWidth = strokeWidth,
            opacity = opacity,
            filled = shapeFillEnabled,
            fillAlpha = ShapeKind.BLOCK_ARROW.preferredFillAlpha
        )
    }

    private fun tryRecognizeResistor(
        points: List<StrokePoint>,
        colorArgb: Long, strokeWidth: Float, opacity: Float
    ): ShapeElement? {
        if (points.size < 10) return null
        val s = points.first()
        val e = points.last()
        val chord = dist(s.x, s.y, e.x, e.y)
        if (chord < 55f) return null
        val ux = (e.x - s.x) / chord
        val uy = (e.y - s.y) / chord
        val nx = -uy
        val ny = ux

        var posDu = 0f
        var negDu = 0f
        var maxPosPerp = 0f
        var maxNegPerp = 0f
        val perps = FloatArray(points.size)
        for (i in points.indices) {
            val dx = points[i].x - s.x
            val dy = points[i].y - s.y
            val p = dx * nx + dy * ny
            perps[i] = p
            if (p > maxPosPerp) maxPosPerp = p
            if (-p > maxNegPerp) maxNegPerp = -p
            if (i > 0) {
                val du = (points[i].x - points[i - 1].x) * ux + (points[i].y - points[i - 1].y) * uy
                if (du > 0f) posDu += du else negDu -= du
            }
        }
        val uBacktrack = if (posDu + negDu > 1f) min(posDu, negDu) / (posDu + negDu) else 0f
        if (uBacktrack > 0.28f) return null

        val maxPerp = max(maxPosPerp, maxNegPerp)
        if (maxPerp !in (chord * 0.06f)..(chord * 0.42f)) return null
        if (maxPosPerp < maxPerp * 0.35f || maxNegPerp < maxPerp * 0.35f) return null

        val peaks = countExtrema(perps, maxPerp * 0.70f)
        if (peaks !in 4..11) return null

        val (sx, sy, ex, ey) = snapLineAngles(s.x, s.y, e.x, e.y)
        return ShapeElement(
            kind = ShapeKind.RESISTOR,
            startX = sx,
            startY = sy,
            endX = ex,
            endY = ey,
            colorArgb = colorArgb,
            strokeWidth = strokeWidth,
            opacity = opacity,
            filled = false,
            fillAlpha = 0f
        )
    }

    private fun tryRecognizeInductorOrSine(
        points: List<StrokePoint>,
        colorArgb: Long, strokeWidth: Float, opacity: Float
    ): ShapeElement? {
        if (points.size < 10) return null
        val s = points.first()
        val e = points.last()
        val chord = dist(s.x, s.y, e.x, e.y)
        if (chord < 55f) return null
        val ux = (e.x - s.x) / chord
        val uy = (e.y - s.y) / chord
        val nx = -uy
        val ny = ux

        var posDu = 0f
        var negDu = 0f
        var maxPosPerp = 0f
        var maxNegPerp = 0f
        val perps = FloatArray(points.size)
        for (i in points.indices) {
            val dx = points[i].x - s.x
            val dy = points[i].y - s.y
            val p = dx * nx + dy * ny
            perps[i] = p
            if (p > maxPosPerp) maxPosPerp = p
            if (-p > maxNegPerp) maxNegPerp = -p
            if (i > 0) {
                val du = (points[i].x - points[i - 1].x) * ux + (points[i].y - points[i - 1].y) * uy
                if (du > 0f) posDu += du else negDu -= du
            }
        }
        val maxPerp = max(maxPosPerp, maxNegPerp)
        if (maxPerp < chord * 0.08f) return null
        val uBacktrack = if (posDu + negDu > 1f) min(posDu, negDu) / (posDu + negDu) else 0f

        val peaks = countExtrema(perps, maxPerp * 0.55f)
        val oneSided = (maxPosPerp > 2.2f * maxNegPerp) || (maxNegPerp > 2.2f * maxPosPerp)
        val (sx, sy, ex, ey) = snapLineAngles(s.x, s.y, e.x, e.y)

        if (oneSided && peaks in 3..6) {
            return ShapeElement(
                kind = ShapeKind.INDUCTOR,
                startX = sx,
                startY = sy,
                endX = ex,
                endY = ey,
                colorArgb = colorArgb,
                strokeWidth = strokeWidth,
                opacity = opacity,
                filled = false,
                fillAlpha = 0f
            )
        }
        if (!oneSided && uBacktrack < 0.15f && peaks == 2) {
            val ratio = min(maxPosPerp, maxNegPerp) / maxPerp.coerceAtLeast(1f)
            if (ratio >= 0.45f) {
                return ShapeElement(
                    kind = ShapeKind.SINE_WAVE,
                    startX = sx,
                    startY = sy,
                    endX = ex,
                    endY = ey,
                    colorArgb = colorArgb,
                    strokeWidth = strokeWidth,
                    opacity = opacity,
                    filled = false,
                    fillAlpha = 0f
                )
            }
        }
        return null
    }

    private fun countExtrema(values: FloatArray, minSwing: Float): Int {
        if (values.size < 3 || minSwing <= 0f) return 0
        var dir = 0
        var mn = values[0]
        var mx = values[0]
        var ext = values[0]
        var count = 0
        for (i in 1 until values.size) {
            val v = values[i]
            if (dir == 0) {
                if (v < mn) mn = v
                if (v > mx) mx = v
                if (v - mn >= minSwing) { dir = 1; ext = v }
                else if (mx - v >= minSwing) { dir = -1; ext = v }
            } else if (dir > 0) {
                if (v > ext) ext = v
                else if (ext - v >= minSwing) { count++; dir = -1; ext = v }
            } else {
                if (v < ext) ext = v
                else if (v - ext >= minSwing) { count++; dir = 1; ext = v }
            }
        }
        return count + if (dir != 0) 1 else 0
    }

    private fun tryRecognizeAxes2D(
        points: List<StrokePoint>,
        minX: Float, minY: Float, maxX: Float, maxY: Float,
        diag: Float,
        colorArgb: Long, strokeWidth: Float, opacity: Float
    ): ShapeElement? {
        val simp = rdpSimplify(points, epsilon = max(14f, diag * 0.12f))
        if (simp.size != 3) return null
        val p0 = simp[0]
        val p1 = simp[1]
        val p2 = simp[2]
        val l1 = dist(p0.x, p0.y, p1.x, p1.y)
        val l2 = dist(p1.x, p1.y, p2.x, p2.y)
        if (l1 < 40f || l2 < 40f) return null
        val interior = 180.0 - turnAngleDeg(p0.x, p0.y, p1.x, p1.y, p2.x, p2.y)
        if (interior !in 72.0..108.0) return null
        val a1 = abs(Math.toDegrees(atan2((p1.y - p0.y).toDouble(), (p1.x - p0.x).toDouble())))
        val a2 = abs(Math.toDegrees(atan2((p2.y - p1.y).toDouble(), (p2.x - p1.x).toDouble())))
        val isHoriz1 = a1 <= 18.0 || a1 >= 162.0
        val isVert1 = abs(a1 - 90.0) <= 18.0
        val isHoriz2 = a2 <= 18.0 || a2 >= 162.0
        val isVert2 = abs(a2 - 90.0) <= 18.0
        if (!((isVert1 && isHoriz2) || (isHoriz1 && isVert2))) return null

        return ShapeElement(
            kind = ShapeKind.AXES_2D,
            startX = minX,
            startY = minY,
            endX = maxX,
            endY = maxY,
            colorArgb = colorArgb,
            strokeWidth = strokeWidth,
            opacity = opacity,
            filled = false,
            fillAlpha = 0f
        )
    }

    private fun buildSnappedRect(
        minX: Float, minY: Float, maxX: Float, maxY: Float,
        colorArgb: Long, strokeWidth: Float, opacity: Float, shapeFillEnabled: Boolean
    ): ShapeElement {
        val w = maxX - minX
        val h = maxY - minY
        val ratio = w / h.coerceAtLeast(1f)
        if (ratio in 0.86f..1.16f) {
            val side = (w + h) * 0.5f
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            return ShapeElement(
                kind = ShapeKind.RECTANGLE,
                startX = cx - side * 0.5f,
                startY = cy - side * 0.5f,
                endX = cx + side * 0.5f,
                endY = cy + side * 0.5f,
                colorArgb = colorArgb,
                strokeWidth = strokeWidth,
                opacity = opacity,
                filled = shapeFillEnabled,
                fillAlpha = 0.11f
            )
        }
        return ShapeElement(
            kind = ShapeKind.RECTANGLE,
            startX = minX,
            startY = minY,
            endX = maxX,
            endY = maxY,
            colorArgb = colorArgb,
            strokeWidth = strokeWidth,
            opacity = opacity,
            filled = shapeFillEnabled,
            fillAlpha = 0.11f
        )
    }

    private fun buildSnappedOval(
        minX: Float, minY: Float, maxX: Float, maxY: Float,
        colorArgb: Long, strokeWidth: Float, opacity: Float, shapeFillEnabled: Boolean
    ): ShapeElement {
        val w = maxX - minX
        val h = maxY - minY
        val ratio = w / h.coerceAtLeast(1f)
        if (ratio in 0.80f..1.25f) {
            val d = (w + h) * 0.5f
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            return ShapeElement(
                kind = ShapeKind.OVAL,
                startX = cx - d * 0.5f,
                startY = cy - d * 0.5f,
                endX = cx + d * 0.5f,
                endY = cy + d * 0.5f,
                colorArgb = colorArgb,
                strokeWidth = strokeWidth,
                opacity = opacity,
                filled = shapeFillEnabled,
                fillAlpha = 0.11f
            )
        }
        return ShapeElement(
            kind = ShapeKind.OVAL,
            startX = minX,
            startY = minY,
            endX = maxX,
            endY = maxY,
            colorArgb = colorArgb,
            strokeWidth = strokeWidth,
            opacity = opacity,
            filled = shapeFillEnabled,
            fillAlpha = 0.11f
        )
    }

    private fun tryRecognizeDoubleOrSingleArrow(
        points: List<StrokePoint>,
        colorArgb: Long,
        strokeWidth: Float,
        opacity: Float
    ): ShapeElement? {
        if (points.size < 8) return null
        val n = points.size

        // Check tail hook (shaft -> sharp reversal hook at end)
        val splitMin = (n * 0.62f).toInt().coerceAtLeast(3)
        val splitMax = (n * 0.88f).toInt().coerceAtMost(n - 3)
        if (splitMin >= splitMax) return null

        val s = points.first()
        var bestTipIdx = -1
        var bestDist = -1f
        for (i in splitMin..splitMax) {
            val d = dist(s.x, s.y, points[i].x, points[i].y)
            if (d > bestDist) {
                bestDist = d
                bestTipIdx = i
            }
        }
        if (bestTipIdx < 3 || bestDist < 45f) return null
        val tip = points[bestTipIdx]
        val end = points.last()
        val tailHookLen = dist(tip.x, tip.y, end.x, end.y)
        if (tailHookLen !in (bestDist * 0.12f)..(bestDist * 0.45f)) return null
        if (turnAngleDeg(s.x, s.y, tip.x, tip.y, end.x, end.y) < 110.0) return null

        // Check optional start hook (first 12..38% reverses back to start tip)
        var startTipIdx = 0
        var hasStartHook = false
        val startMin = (n * 0.10f).toInt().coerceAtLeast(2)
        val startMax = (n * 0.36f).toInt().coerceAtMost(bestTipIdx - 3)
        if (startMin < startMax) {
            var farIdx = -1
            var farDist = -1f
            for (i in startMin..startMax) {
                val d = dist(tip.x, tip.y, points[i].x, points[i].y)
                if (d > farDist) {
                    farDist = d
                    farIdx = i
                }
            }
            if (farIdx in startMin..startMax) {
                val stHookLen = dist(points[farIdx].x, points[farIdx].y, s.x, s.y)
                if (stHookLen in (farDist * 0.12f)..(farDist * 0.45f) &&
                    turnAngleDeg(s.x, s.y, points[farIdx].x, points[farIdx].y, tip.x, tip.y) >= 110.0
                ) {
                    startTipIdx = farIdx
                    hasStartHook = true
                }
            }
        }

        val shaftStart = points[startTipIdx]
        val shaftLen = dist(shaftStart.x, shaftStart.y, tip.x, tip.y)
        if (shaftLen < 40f) return null
        var maxShaftDev = 0f
        for (i in startTipIdx..bestTipIdx) {
            maxShaftDev = max(maxShaftDev, pointToLineDistance(points[i].x, points[i].y, shaftStart.x, shaftStart.y, tip.x, tip.y))
        }
        if (maxShaftDev > max(14f, shaftLen * 0.09f)) return null

        val (sx, sy, ex, ey) = snapLineAngles(shaftStart.x, shaftStart.y, tip.x, tip.y)
        return ShapeElement(
            kind = if (hasStartHook) ShapeKind.DOUBLE_ARROW else ShapeKind.ARROW,
            startX = sx,
            startY = sy,
            endX = ex,
            endY = ey,
            colorArgb = colorArgb,
            strokeWidth = strokeWidth,
            opacity = opacity,
            filled = false,
            fillAlpha = 0f
        )
    }

    private data class SnappedLine(val sx: Float, val sy: Float, val ex: Float, val ey: Float)

    private fun snapLineAngles(x1: Float, y1: Float, x2: Float, y2: Float): SnappedLine {
        val len = dist(x1, y1, x2, y2)
        val angleDeg = Math.toDegrees(atan2((y2 - y1).toDouble(), (x2 - x1).toDouble()))
        val nearest45 = round(angleDeg / 45.0) * 45.0
        return if (abs(angleDeg - nearest45) <= 6.5) {
            val rad = Math.toRadians(nearest45)
            SnappedLine(x1, y1, x1 + (len * cos(rad)).toFloat(), y1 + (len * sin(rad)).toFloat())
        } else {
            SnappedLine(x1, y1, x2, y2)
        }
    }

    // -------------------------------------------------------------------------
    // 3. Scribble-to-Erase Detection (Samsung Notes / GoodNotes style)
    // -------------------------------------------------------------------------

    private data class ScribbleParams(
        val minReversals: Int,
        val minSweepRatio: Float,
        val minDensity: Float,
        val minSweepHits: Int,
        val minCoverage: Float,
        val maxDurationMs: Int,
        val hitPadding: Float
    )

    private fun paramsFor(sensitivity: ScribbleSensitivity): ScribbleParams = when (sensitivity) {
        // Strict default: >= 5 dense back-and-forth passes sitting ON TOP of the ink
        ScribbleSensitivity.LOW -> ScribbleParams(4, 0.40f, 3.3f, 3, 0.42f, 3200, 5f)
        ScribbleSensitivity.MEDIUM -> ScribbleParams(3, 0.36f, 2.85f, 3, 0.35f, 3800, 6.5f)
        ScribbleSensitivity.HIGH -> ScribbleParams(3, 0.32f, 2.5f, 2, 0.28f, 4500, 8f)
    }

    /**
     * Multi-angle directional-backtracking scribble-to-erase detector:
     * - Rejects cursive handwriting (like tall `"hola"` where `height > width` or one-way
     *   left-to-right loops) by requiring bidirectional X backtracking (Mode A), a skinny
     *   pure vertical scrub (Mode B), or an extreme sharp-V sawtooth (Mode C).
     * - Detects real horizontal AND diagonal right-handed wrist scribbles across 8 angles.
     * - Requires dense self-overlapping passes truly covering the target stroke.
     */
    fun detectScribbleEraseTargets(
        scribblePoints: List<StrokePoint>,
        existingStrokes: List<InkStroke>,
        eraseHighlighterOnly: Boolean = false,
        sensitivity: ScribbleSensitivity = ScribbleSensitivity.LOW
    ): Set<String> {
        if (scribblePoints.size < 14 || existingStrokes.isEmpty()) return emptySet()
        val params = paramsFor(sensitivity)

        // Quick gesture only (slow cursive phrases are never scribbles)
        val durationMs = scribblePoints.last().timestampDeltaMs - scribblePoints.first().timestampDeltaMs
        if (durationMs > params.maxDurationMs) return emptySet()

        val minX = scribblePoints.minOf { it.x }
        val maxX = scribblePoints.maxOf { it.x }
        val minY = scribblePoints.minOf { it.y }
        val maxY = scribblePoints.maxOf { it.y }
        val w = (maxX - minX).coerceAtLeast(1f)
        val h = (maxY - minY).coerceAtLeast(1f)
        val diag = hypot(w.toDouble(), h.toDouble()).toFloat()
        if (diag < 26f) return emptySet()

        val totalLen = polylineLength(scribblePoints)
        val density = totalLen / diag
        if (totalLen < 105f || density < params.minDensity) return emptySet()

        // Directional travel & backtracking ratios (separates left-to-right cursive from scrubbing!)
        var posDx = 0f
        var negDx = 0f
        var posDy = 0f
        var negDy = 0f
        for (i in 1 until scribblePoints.size) {
            val dx = scribblePoints[i].x - scribblePoints[i - 1].x
            val dy = scribblePoints[i].y - scribblePoints[i - 1].y
            if (dx > 0f) posDx += dx else negDx -= dx
            if (dy > 0f) posDy += dy else negDy -= dy
        }
        val totalAbsDx = posDx + negDx
        val totalAbsDy = posDy + negDy
        val xBacktrackRatio = if (totalAbsDx > 1f) min(posDx, negDx) / totalAbsDx else 0f
        val yBacktrackRatio = if (totalAbsDy > 1f) min(posDy, negDy) / totalAbsDy else 0f

        val sweeps: List<List<StrokePoint>>
        var requiredSweepHits = params.minSweepHits

        if (xBacktrackRatio >= 0.24f) {
            // Mode A — Horizontal / Diagonal Bidirectional Scrub across 8 projection angles
            val angles = listOf(0.0, 22.5, 45.0, 67.5, 90.0, 112.5, 135.0, 157.5)
            var bestSweeps: List<List<StrokePoint>> = emptyList()
            for (angle in angles) {
                val candidate = extractProjectedSweeps(
                    scribblePoints,
                    angleDeg = angle,
                    minSweepRatio = params.minSweepRatio,
                    minAbsSweep = 16f
                ).sweeps
                if (candidate.size > bestSweeps.size) bestSweeps = candidate
            }
            if (bestSweeps.size - 1 < params.minReversals) return emptySet()

            // Require non-hollow self-retracing so closed rectangles/ovals/2-loop flourishes never trigger
            val overlapTol = max(18f, diag * 0.15f)
            var nonAdjacentOverlaps = 0
            for (a in bestSweeps.indices) {
                for (b in a + 2 until bestSweeps.size) {
                    if (polylinesWithin(bestSweeps[a], bestSweeps[b], overlapTol)) {
                        nonAdjacentOverlaps++
                        if (nonAdjacentOverlaps >= 2) break
                    }
                }
                if (nonAdjacentOverlaps >= 2) break
            }
            if (nonAdjacentOverlaps < 2) return emptySet()
            sweeps = bestSweeps
        } else if (w <= 0.35f * h && yBacktrackRatio >= 0.36f) {
            // Mode B — Skinny Pure Vertical Scrub
            if (density < max(3.8f, params.minDensity)) return emptySet()
            val res = extractProjectedSweeps(
                scribblePoints,
                angleDeg = 90.0,
                minSweepRatio = 0.56f,
                minAbsSweep = 18f
            )
            if (res.sweeps.size - 1 < max(4, params.minReversals)) return emptySet()
            sweeps = res.sweeps
        } else {
            // Mode C — Extreme One-Way Sawtooth Scratch (rejects cursive "hola", "minimum", "mama")
            if (density < 4.5f) return emptySet()
            val res = extractProjectedSweeps(
                scribblePoints,
                angleDeg = 90.0,
                minSweepRatio = 0.58f,
                minAbsSweep = 20f
            )
            if (res.sweeps.size - 1 < 6) return emptySet()
            if (res.turnIndices.isEmpty()) return emptySet()
            var sharpTurns = 0
            for (tIdx in res.turnIndices) {
                val center = scribblePoints[tIdx]
                var bIdx = tIdx
                while (bIdx > 0 && dist(scribblePoints[bIdx].x, scribblePoints[bIdx].y, center.x, center.y) < 12f) {
                    bIdx--
                }
                var aIdx = tIdx
                while (aIdx < scribblePoints.lastIndex && dist(scribblePoints[aIdx].x, scribblePoints[aIdx].y, center.x, center.y) < 12f) {
                    aIdx++
                }
                val bPt = scribblePoints[bIdx]
                val aPt = scribblePoints[aIdx]
                if (turnAngleDeg(bPt.x, bPt.y, center.x, center.y, aPt.x, aPt.y) >= 130.0) {
                    sharpTurns++
                }
            }
            if (sharpTurns.toFloat() / res.turnIndices.size < 0.70f) return emptySet()
            sweeps = res.sweeps
            requiredSweepHits = 4
        }

        // Check REAL coverage of existing strokes (never delete neighbours or on blank paper!)
        val hitIds = mutableSetOf<String>()
        for (stroke in existingStrokes) {
            if (stroke.points.isEmpty()) continue
            val isHl = stroke.isHighlighter || stroke.tool == PenTool.HIGHLIGHTER
            if (eraseHighlighterOnly && !isHl) continue

            val touchDist = params.hitPadding + stroke.baseWidth * 0.5f
            val sMinX = stroke.points.minOf { it.x }
            val sMaxX = stroke.points.maxOf { it.x }
            val sMinY = stroke.points.minOf { it.y }
            val sMaxY = stroke.points.maxOf { it.y }
            // Fast reject: bounding boxes don't even overlap
            if (sMaxX < minX - touchDist || sMinX > maxX + touchDist ||
                sMaxY < minY - touchDist || sMinY > maxY + touchDist
            ) continue

            // Most of the stroke length must lie inside the scribbled area itself
            val boxPad = stroke.baseWidth * 0.5f + 4f
            val coverage = coverageInsideBox(
                stroke.points,
                minX - boxPad, minY - boxPad, maxX + boxPad, maxY + boxPad
            )
            if (coverage < params.minCoverage) continue

            // Several distinct passes must cross or touch the stroke
            var sweepHits = 0
            for (sweep in sweeps) {
                if (polylinesWithin(sweep, stroke.points, touchDist)) {
                    sweepHits++
                    if (sweepHits >= requiredSweepHits) break
                }
            }
            if (sweepHits >= requiredSweepHits) hitIds.add(stroke.id)
        }
        return hitIds
    }

    private data class SweepExtraction(
        val sweeps: List<List<StrokePoint>>,
        val turnIndices: List<Int>
    )

    private fun extractProjectedSweeps(
        points: List<StrokePoint>,
        angleDeg: Double,
        minSweepRatio: Float,
        minAbsSweep: Float
    ): SweepExtraction {
        val rad = Math.toRadians(angleDeg)
        val ux = cos(rad).toFloat()
        val uy = sin(rad).toFloat()
        val proj = FloatArray(points.size) { i -> points[i].x * ux + points[i].y * uy }
        var pMin = proj[0]
        var pMax = proj[0]
        for (v in proj) {
            if (v < pMin) pMin = v
            if (v > pMax) pMax = v
        }
        val axisSpan = (pMax - pMin).coerceAtLeast(1f)
        val minSweep = max(minAbsSweep, axisSpan * minSweepRatio)

        var dir = 0
        var minVal = proj[0]
        var minIdx = 0
        var maxVal = proj[0]
        var maxIdx = 0
        var lastExtreme = proj[0]
        var lastExtremeIdx = 0
        val turnIndices = mutableListOf<Int>()

        for (i in 1 until proj.size) {
            val v = proj[i]
            if (dir == 0) {
                if (v < minVal) { minVal = v; minIdx = i }
                if (v > maxVal) { maxVal = v; maxIdx = i }
                if (v - minVal >= minSweep) {
                    if (minIdx > 0) turnIndices.add(minIdx)
                    dir = 1
                    lastExtreme = v
                    lastExtremeIdx = i
                } else if (maxVal - v >= minSweep) {
                    if (maxIdx > 0) turnIndices.add(maxIdx)
                    dir = -1
                    lastExtreme = v
                    lastExtremeIdx = i
                }
            } else if (dir > 0) {
                if (v > lastExtreme) {
                    lastExtreme = v
                    lastExtremeIdx = i
                } else if (lastExtreme - v >= minSweep) {
                    turnIndices.add(lastExtremeIdx)
                    dir = -1
                    lastExtreme = v
                    lastExtremeIdx = i
                }
            } else {
                if (v < lastExtreme) {
                    lastExtreme = v
                    lastExtremeIdx = i
                } else if (v - lastExtreme >= minSweep) {
                    turnIndices.add(lastExtremeIdx)
                    dir = 1
                    lastExtreme = v
                    lastExtremeIdx = i
                }
            }
        }

        val boundaries = buildList {
            add(0)
            addAll(turnIndices)
            add(points.lastIndex)
        }.distinct().sorted()
        val sweeps = mutableListOf<List<StrokePoint>>()
        for (b in 0 until boundaries.lastIndex) {
            val from = boundaries[b]
            val to = boundaries[b + 1]
            if (to > from) sweeps.add(points.subList(from, to + 1))
        }
        return SweepExtraction(sweeps, turnIndices)
    }

    private fun coverageInsideBox(
        pts: List<StrokePoint>,
        left: Float, top: Float, right: Float, bottom: Float
    ): Float {
        fun inside(x: Float, y: Float) = x in left..right && y in top..bottom
        if (pts.size == 1) return if (inside(pts[0].x, pts[0].y)) 1f else 0f
        var total = 0f
        var covered = 0f
        for (i in 1 until pts.size) {
            val a = pts[i - 1]
            val b = pts[i]
            val len = dist(a.x, a.y, b.x, b.y).coerceAtLeast(0.01f)
            total += len
            if (inside((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)) covered += len
        }
        return if (total <= 0f) 0f else covered / total
    }

    private fun polylinesWithin(a: List<StrokePoint>, b: List<StrokePoint>, maxDist: Float): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        if (b.size == 1) {
            val p = b[0]
            if (a.size == 1) return dist(p.x, p.y, a[0].x, a[0].y) <= maxDist
            for (i in 1 until a.size) {
                if (pointToLineDistance(p.x, p.y, a[i - 1].x, a[i - 1].y, a[i].x, a[i].y) <= maxDist) return true
            }
            return false
        }
        if (a.size == 1) return polylinesWithin(b, a, maxDist)
        for (i in 1 until a.size) {
            val a0 = a[i - 1]
            val a1 = a[i]
            val aMinX = min(a0.x, a1.x) - maxDist
            val aMaxX = max(a0.x, a1.x) + maxDist
            val aMinY = min(a0.y, a1.y) - maxDist
            val aMaxY = max(a0.y, a1.y) + maxDist
            for (j in 1 until b.size) {
                val b0 = b[j - 1]
                val b1 = b[j]
                if (max(b0.x, b1.x) < aMinX || min(b0.x, b1.x) > aMaxX ||
                    max(b0.y, b1.y) < aMinY || min(b0.y, b1.y) > aMaxY
                ) continue
                if (segmentDistance(a0, a1, b0, b1) <= maxDist) return true
            }
        }
        return false
    }

    private fun segmentDistance(p1: StrokePoint, p2: StrokePoint, q1: StrokePoint, q2: StrokePoint): Float {
        if (segmentsIntersect(p1, p2, q1, q2)) return 0f
        return min(
            min(
                pointToLineDistance(p1.x, p1.y, q1.x, q1.y, q2.x, q2.y),
                pointToLineDistance(p2.x, p2.y, q1.x, q1.y, q2.x, q2.y)
            ),
            min(
                pointToLineDistance(q1.x, q1.y, p1.x, p1.y, p2.x, p2.y),
                pointToLineDistance(q2.x, q2.y, p1.x, p1.y, p2.x, p2.y)
            )
        )
    }

    private fun segmentsIntersect(p1: StrokePoint, p2: StrokePoint, q1: StrokePoint, q2: StrokePoint): Boolean {
        fun cross(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float): Float =
            (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)
        val d1 = cross(q1.x, q1.y, q2.x, q2.y, p1.x, p1.y)
        val d2 = cross(q1.x, q1.y, q2.x, q2.y, p2.x, p2.y)
        val d3 = cross(p1.x, p1.y, p2.x, p2.y, q1.x, q1.y)
        val d4 = cross(p1.x, p1.y, p2.x, p2.y, q2.x, q2.y)
        return ((d1 > 0f && d2 < 0f) || (d1 < 0f && d2 > 0f)) &&
            ((d3 > 0f && d4 < 0f) || (d3 < 0f && d4 > 0f))
    }

    // -------------------------------------------------------------------------
    // Geometry Helpers
    // -------------------------------------------------------------------------

    private fun simplifyClosedPolygon(points: List<StrokePoint>, epsilon: Float): List<StrokePoint> {
        val raw = rdpSimplify(points, epsilon)
        val trimmed = if (raw.size >= 2 && dist(raw.first().x, raw.first().y, raw.last().x, raw.last().y) <= epsilon * 1.4f) {
            raw.dropLast(1)
        } else {
            raw
        }
        // Merge nearly collinear consecutive corners
        val out = mutableListOf<StrokePoint>()
        if (trimmed.size <= 3) return trimmed
        for (i in trimmed.indices) {
            val prev = trimmed[(i - 1 + trimmed.size) % trimmed.size]
            val curr = trimmed[i]
            val next = trimmed[(i + 1) % trimmed.size]
            val turn = turnAngleDeg(prev.x, prev.y, curr.x, curr.y, next.x, next.y)
            if (turn >= 34.0) out.add(curr)
        }
        return out
    }

    private fun rdpSimplify(pts: List<StrokePoint>, epsilon: Float): List<StrokePoint> {
        if (pts.size < 3) return pts
        var maxDist = -1f
        var index = 0
        val start = pts.first()
        val end = pts.last()
        for (i in 1 until pts.lastIndex) {
            val d = pointToLineDistance(pts[i].x, pts[i].y, start.x, start.y, end.x, end.y)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }
        return if (maxDist > epsilon) {
            val left = rdpSimplify(pts.subList(0, index + 1), epsilon)
            val right = rdpSimplify(pts.subList(index, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun polylineLength(pts: List<StrokePoint>): Float {
        var total = 0f
        for (i in 1 until pts.size) {
            total += dist(pts[i - 1].x, pts[i - 1].y, pts[i].x, pts[i].y)
        }
        return total
    }

    private fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float =
        hypot((x2 - x1).toDouble(), (y2 - y1).toDouble()).toFloat()

    private fun pointToLineDistance(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1
        val dy = y2 - y1
        val lenSq = dx * dx + dy * dy
        if (lenSq == 0f) return dist(px, py, x1, y1)
        val t = (((px - x1) * dx + (py - y1) * dy) / lenSq).coerceIn(0f, 1f)
        return dist(px, py, x1 + t * dx, y1 + t * dy)
    }

    private fun turnAngleDeg(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float): Double {
        val v1x = (x2 - x1).toDouble()
        val v1y = (y2 - y1).toDouble()
        val v2x = (x3 - x2).toDouble()
        val v2y = (y3 - y2).toDouble()
        val m1 = hypot(v1x, v1y)
        val m2 = hypot(v2x, v2y)
        if (m1 < 1e-4 || m2 < 1e-4) return 0.0
        val cosA = ((v1x * v2x + v1y * v2y) / (m1 * m2)).coerceIn(-1.0, 1.0)
        return acos(cosA) * (180.0 / PI)
    }
}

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
    // 2. Hold-to-Shape Recognition (Line, Arrow, Circle/Oval, Triangle, Rect)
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
            // Check open Arrow first: straight shaft (~72-86%) + sharp reversal hook at tail
            tryRecognizeArrow(points, colorArgb, strokeWidth, opacity)?.let { return it }

            // Check open straight Line (snap angle to 0/45/90 degrees if within 6°)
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

        // Closed loop: evaluate polygon simplification first so sharp corners aren't misread as ovals
        val simplified = simplifyClosedPolygon(points, epsilon = max(14f, diag * 0.095f))

        // Check Triangle (exact 3 dominant corners!)
        if (simplified.size == 3) {
            return ShapeElement(
                kind = ShapeKind.TRIANGLE,
                startX = simplified[0].x,
                startY = simplified[0].y,
                midX = simplified[1].x,
                midY = simplified[1].y,
                endX = simplified[2].x,
                endY = simplified[2].y,
                colorArgb = colorArgb,
                strokeWidth = strokeWidth,
                opacity = opacity,
                filled = shapeFillEnabled,
                fillAlpha = 0.11f
            )
        }

        // Evaluate Ellipse / Circle radial goodness-of-fit
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val rx = w * 0.5f
        val ry = h * 0.5f
        var radialErrSum = 0f
        for (pt in points) {
            val nx = (pt.x - cx) / rx
            val ny = (pt.y - cy) / ry
            val r = hypot(nx.toDouble(), ny.toDouble()).toFloat()
            radialErrSum += abs(r - 1f)
        }
        val meanRadialErr = radialErrSum / points.size

        // Evaluate bounding Rectangle fill/edge conformity
        var rectEdgeErrSum = 0f
        for (pt in points) {
            val dEdge = min(
                min(abs(pt.x - minX), abs(maxX - pt.x)),
                min(abs(pt.y - minY), abs(maxY - pt.y))
            )
            rectEdgeErrSum += dEdge
        }
        val meanRectErrNorm = (rectEdgeErrSum / points.size) / min(w, h).coerceAtLeast(1f)

        if (simplified.size == 4 && meanRectErrNorm < 0.16f && meanRectErrNorm < meanRadialErr * 0.95f) {
            return buildSnappedRect(minX, minY, maxX, maxY, colorArgb, strokeWidth, opacity, shapeFillEnabled)
        }

        if (meanRadialErr < 0.16f) {
            return buildSnappedOval(minX, minY, maxX, maxY, colorArgb, strokeWidth, opacity, shapeFillEnabled)
        }

        return when {
            simplified.size == 4 -> buildSnappedRect(minX, minY, maxX, maxY, colorArgb, strokeWidth, opacity, shapeFillEnabled)
            simplified.size == 3 -> ShapeElement(
                kind = ShapeKind.TRIANGLE,
                startX = simplified[0].x,
                startY = simplified[0].y,
                midX = simplified[1].x,
                midY = simplified[1].y,
                endX = simplified[2].x,
                endY = simplified[2].y,
                colorArgb = colorArgb,
                strokeWidth = strokeWidth,
                opacity = opacity,
                filled = shapeFillEnabled,
                fillAlpha = 0.11f
            )
            meanRectErrNorm < 0.18f -> buildSnappedRect(minX, minY, maxX, maxY, colorArgb, strokeWidth, opacity, shapeFillEnabled)
            else -> buildSnappedOval(minX, minY, maxX, maxY, colorArgb, strokeWidth, opacity, shapeFillEnabled)
        }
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

    private fun tryRecognizeArrow(
        points: List<StrokePoint>,
        colorArgb: Long,
        strokeWidth: Float,
        opacity: Float
    ): ShapeElement? {
        if (points.size < 8) return null
        val splitMin = (points.size * 0.62f).toInt().coerceAtLeast(3)
        val splitMax = (points.size * 0.88f).toInt().coerceAtMost(points.lastIndex - 2)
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
        val hookLen = dist(tip.x, tip.y, end.x, end.y)
        if (hookLen !in (bestDist * 0.12f)..(bestDist * 0.45f)) return null

        // Shaft must be straight
        var maxShaftDev = 0f
        for (i in 0..bestTipIdx) {
            maxShaftDev = max(maxShaftDev, pointToLineDistance(points[i].x, points[i].y, s.x, s.y, tip.x, tip.y))
        }
        if (maxShaftDev > max(14f, bestDist * 0.09f)) return null

        // Hook angle relative to shaft reverse must be acute (< 70°)
        val angle = turnAngleDeg(s.x, s.y, tip.x, tip.y, end.x, end.y)
        if (angle < 110.0) return null

        val (sx, sy, ex, ey) = snapLineAngles(s.x, s.y, tip.x, tip.y)
        return ShapeElement(
            kind = ShapeKind.ARROW,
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

package com.inknotes.tablet.canvas

import com.inknotes.tablet.model.InkStroke
import com.inknotes.tablet.model.PenTool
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

    fun detectScribbleEraseTargets(
        scribblePoints: List<StrokePoint>,
        existingStrokes: List<InkStroke>,
        eraseHighlighterOnly: Boolean = false
    ): Set<String> {
        if (scribblePoints.size < 12 || existingStrokes.isEmpty()) return emptySet()

        val minX = scribblePoints.minOf { it.x }
        val maxX = scribblePoints.maxOf { it.x }
        val minY = scribblePoints.minOf { it.y }
        val maxY = scribblePoints.maxOf { it.y }
        val w = (maxX - minX).coerceAtLeast(1f)
        val h = (maxY - minY).coerceAtLeast(1f)
        val diag = hypot(w.toDouble(), h.toDouble()).toFloat()
        if (diag < 28f) return emptySet()

        val totalLen = polylineLength(scribblePoints)
        // Scribbles pack a lot of ink length inside a compact bounding box
        if (totalLen / diag < 2.5f) return emptySet()

        // Count sharp back-and-forth sweeps along the dominant axis
        val useX = w >= h
        val span = if (useX) w else h
        val minSweep = span * 0.28f
        var dir = 0
        var lastExtreme = if (useX) scribblePoints.first().x else scribblePoints.first().y
        var reversals = 0
        for (i in 1 until scribblePoints.size) {
            val v = if (useX) scribblePoints[i].x else scribblePoints[i].y
            val delta = v - lastExtreme
            if (dir == 0) {
                if (abs(delta) >= minSweep) {
                    dir = if (delta > 0f) 1 else -1
                    lastExtreme = v
                }
            } else if (dir > 0) {
                if (v > lastExtreme) {
                    lastExtreme = v
                } else if (lastExtreme - v >= minSweep) {
                    reversals++
                    dir = -1
                    lastExtreme = v
                }
            } else {
                if (v < lastExtreme) {
                    lastExtreme = v
                } else if (v - lastExtreme >= minSweep) {
                    reversals++
                    dir = 1
                    lastExtreme = v
                }
            }
        }
        if (reversals < 3) return emptySet()

        // Check actual spatial overlap with existing strokes (never delete on blank paper!)
        val hitIds = mutableSetOf<String>()
        for (stroke in existingStrokes) {
            val isHl = stroke.isHighlighter || stroke.tool == PenTool.HIGHLIGHTER
            if (eraseHighlighterOnly && !isHl) continue

            val threshold = 24f + stroke.baseWidth * 0.5f
            var hitCount = 0
            for (sp in scribblePoints) {
                if (stroke.points.any { dist(sp.x, sp.y, it.x, it.y) <= threshold }) {
                    hitCount++
                    if (hitCount >= 2) {
                        hitIds.add(stroke.id)
                        break
                    }
                }
            }
        }
        return hitIds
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

// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.core.autoscan

import com.bookcovermatcher.core.vision.ImageOps
import com.bookcovermatcher.core.vision.PixelImage
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Coordinates of the upright viewport, clockwise from top left. */
internal data class Corner(val x: Float, val y: Float)

internal data class Boundary(val points: List<Corner>) {
    fun movement(other: Boundary) = points.indices.maxOf { i ->
        hypot(points[i].x - other.points[i].x, points[i].y - other.points[i].y)
    }

    /** Keep an editable crop convex and clockwise. Reject collapsed or crossed corners. */
    fun adjusted(index: Int, position: Corner): Boundary {
        val next = points.toMutableList()
        next[index] = Corner(position.x.coerceIn(0f, 1f), position.y.coerceIn(0f, 1f))
        for (i in next.indices) {
            val a = next[i]
            val b = next[(i + 1) % 4]
            val c = next[(i + 2) % 4]
            val turn = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (!turn.isFinite() || turn < .01f) return this
        }
        return Boundary(next)
    }

    /** Convert back to the original buffer's coordinate system, preserving vertex order. */
    fun sensorPoints(rotation: Int) = points.map { (x, y) ->
        when (rotation) {
            0 -> Corner(x, y)
            90 -> Corner(y, 1 - x)
            180 -> Corner(1 - x, 1 - y)
            270 -> Corner(1 - y, x)
            else -> error("Invalid camera rotation")
        }
    }

    companion object {
        val FULL = Boundary(listOf(Corner(0f, 0f), Corner(1f, 0f), Corner(1f, 1f), Corner(0f, 1f)))
    }
}

/** An upright view of just the visible crop. Avoid converting a full color bitmap for every tick. */
internal class Luma(val samples: IntArray, val width: Int, val height: Int) {
    val mean = samples.sum().toFloat() / samples.size

    companion object {
        fun camera(
            bytes: ByteBuffer, rowStride: Int, pixelStride: Int, left: Int, top: Int,
            width: Int, height: Int, rotation: Int,
        ): Luma {
            val origin = bytes.position() + top * rowStride + left * pixelStride
            return sample(width, height, rotation) { x, y ->
                bytes.get(origin + y * rowStride + x * pixelStride).toInt() and 255
            }
        }

        fun photo(image: PixelImage) = sample(image.width, image.height, 0) { x, y ->
            ImageOps.luma(image.argb[y * image.width + x]).roundToInt()
        }

        private inline fun sample(width: Int, height: Int, rotation: Int, gray: (Int, Int) -> Int): Luma {
            val scale = minOf(1f, 288f / maxOf(width, height))
            val w = (width * scale).roundToInt().coerceAtLeast(1)
            val h = (height * scale).roundToInt().coerceAtLeast(1)
            val pixels = IntArray(w * h)
            // Average four sub-samples to suppress moiré from fine cover illustrations.
            for (y in 0 until h) {
                val top = (4 * y + 1) * height / (4 * h)
                val bottom = (4 * y + 3) * height / (4 * h)
                for (x in 0 until w) {
                    val left = (4 * x + 1) * width / (4 * w)
                    val right = (4 * x + 3) * width / (4 * w)
                    val index = when (rotation) {
                        0 -> y * w + x
                        90 -> x * h + h - 1 - y
                        180 -> (h - 1 - y) * w + w - 1 - x
                        270 -> (w - 1 - x) * h + y
                        else -> error("Invalid camera rotation")
                    }
                    pixels[index] = (gray(left, top) + gray(left, bottom) +
                        gray(right, top) + gray(right, bottom) + 2) / 4
                }
            }
            return if (rotation % 180 == 0) Luma(pixels, w, h) else Luma(pixels, h, w)
        }
    }
}

/**
 * BCM's implementation of PDFasti's line-based scan method. Cover art often has no dominant
 * paper color. Find long edges of either polarity and validate each side against its actual
 * length. Only a complete, convex four-sided outline can drive the automatic shutter.
 */
internal class CoverDetector(private val frame: Luma) {
    private val w = frame.width
    private val h = frame.height
    private val gray = frame.samples

    private data class Line(val slope: Float, val intercept: Float) {
        fun meet(vertical: Line): Corner? {
            val determinant = 1f - vertical.slope * slope
            if (determinant < .55f) return null
            val x = (vertical.intercept + vertical.slope * intercept) / determinant
            return Corner(x, slope * x + intercept)
        }
    }

    fun detect(): Boundary? {
        if (minOf(w, h) < 40) return null
        val (left, right) = findSides(horizontal = false)
        if (left.isEmpty() || right.isEmpty()) return null
        val (top, bottom) = findSides(horizontal = true)
        var best: Boundary? = null
        var bestScore = 0f
        for (t in top) for (b in bottom) for (l in left) for (r in right) {
            val p = listOf(t.meet(l) ?: continue, t.meet(r) ?: continue,
                b.meet(r) ?: continue, b.meet(l) ?: continue)
            if (p.any { it.x < 1 || it.y < 1 || it.x > w - 1 || it.y > h - 1 }) continue
            val score = evaluate(p)
            if (score > bestScore) {
                best = Boundary(p.map { Corner(it.x / w, it.y / h) })
                bestScore = score
            }
        }
        return best
    }

    private fun value(x: Float, y: Float) =
        gray[y.toInt().coerceIn(0, h - 1) * w + x.toInt().coerceIn(0, w - 1)]

    private fun evaluate(p: List<Corner>): Float {
        var area = 0f
        var support = 0f
        for (i in p.indices) {
            val a = p[i]
            val b = p[(i + 1) % 4]
            val c = p[(i + 2) % 4]
            val dx = b.x - a.x
            val dy = b.y - a.y
            if (dx * (c.y - b.y) - dy * (c.x - b.x) < .055f * w * h) return 0f
            area += a.x * b.y - b.x * a.y
            // Count corroborating gradients along the segment, ignoring the rounded corners.
            var count = 0
            val k = 2.5f / hypot(dx, dy)
            for (j in 2..30) {
                val x = a.x + dx * j / 32
                val y = a.y + dy * j / 32
                val outside = value(x + dy * k, y - dx * k)
                val desk = value(x + dy * k * 2, y - dx * k * 2)
                val inside = value(x - dy * k, y + dx * k)
                // A noisy texture has strong differences everywhere, including *outside* the
                // proposed edge. Accept a side only where the actual boundary dominates.
                if (abs(outside - inside) >= maxOf(13, abs(outside - desk) * 2)) count++
            }
            if (count < 19) return 0f
            support += count / 116f
        }
        val fraction = area / (2 * w * h)
        return if (fraction in .16f.. .98f) support + fraction * .8f else 0f
    }

    /** Vote for nearby slopes suggested by the local gradient, then regress the strongest peaks. */
    private fun findSides(horizontal: Boolean): Pair<List<Line>, List<Line>> {
        val length = if (horizontal) w else h
        val span = if (horizontal) h else w
        val stride = if (horizontal) w else 1
        val along = if (horizontal) 1 else w
        val bins = span / 2 + 1
        // Quantize slopes from −0.8 to +0.8 in steps of 1/40. Coarser steps lose
        // a corner to interior stripes when the cover is strongly foreshortened.
        val votes = IntArray(bins * 65)
        val strength = IntArray(gray.size)
        for (v in 2 until span - 2) for (u in 2 until length - 2) {
            val i = v * stride + u * along
            val normal = gray[i + stride] - gray[i - stride]
            val cross = gray[i + along] - gray[i - along]
            if (abs(normal) < 12 || abs(normal) < abs(cross)) continue
            val weight = minOf(155, abs(normal))
            strength[i] = weight
            val direction = -40 * cross / normal
            for (angle in maxOf(-32, direction - 14)..minOf(32, direction + 14)) {
                val bin = (v * 40 - angle * (u - length / 2) + 40) / 80
                if (bin in 1 until bins) votes[(angle + 32) * bins + bin] += weight
            }
        }

        fun candidates(first: Boolean): List<Line> = buildList {
            repeat(4) {
                var peak = -1
                var threshold = length * 6
                for (i in votes.indices) {
                    if (votes[i] <= threshold) continue
                    val center = (i % bins) * 2
                    if (if (first) center > span * .46f else center < span * .54f) continue
                    peak = i
                    threshold = votes[i]
                }
                if (peak < 0) return@buildList
                val bin = peak % bins
                val angle = peak / bins
                val slope = (angle - 32) / 40f
                for (a in maxOf(0, angle - 10)..minOf(64, angle + 10)) {
                    for (b in maxOf(0, bin - 5)..minOf(bins - 1, bin + 5)) votes[a * bins + b] = 0
                }
                var mass = 0.0
                var x = 0.0
                var y = 0.0
                var xx = 0.0
                var xy = 0.0
                for (u in 2 until length - 2) {
                    val predicted = bin * 2 + slope * (u - length / 2)
                    for (v in maxOf(2, predicted.roundToInt() - 3)..minOf(span - 3, predicted.roundToInt() + 3)) {
                        val weight = strength[v * stride + u * along].toDouble()
                        mass += weight
                        x += weight * u
                        y += weight * v
                        xx += weight * u * u
                        xy += weight * u * v
                    }
                }
                val variance = mass * xx - x * x
                if (variance <= 0.0) return@repeat
                val fit = (mass * xy - x * y) / variance
                add(Line(fit.toFloat(), ((y - fit * x) / mass + .5 * (1 - fit)).toFloat()))
            }
        }
        return candidates(true) to candidates(false)
    }
}

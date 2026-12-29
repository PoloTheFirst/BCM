// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.core.autoscan

import kotlin.math.abs
import kotlin.math.sqrt

enum class ScanPhase {
    FIND_EDGES, HOLD_STILL, TOO_DARK, TOO_BRIGHT, STABILIZING, SAME_COVER, CAPTURED, PAUSED
}

data class ScanTick(
    val phase: ScanPhase,
    val stableCount: Int,
    val stableTarget: Int,
    val sharp: Boolean,
    val lit: Boolean,
    val steady: Boolean,
    val capture: Boolean,
    val sharpness: Float,
    val brightness: Float,
    val remainingSeconds: Int = 0,
)

/** Coarse print contrast from the interior. Never persist these samples or use them to infer a title. */
internal class CoverAppearance private constructor(
    val light: Float,
    val detail: Float,
    private val print: FloatArray,
) {
    private val energy = print.fold(0f) { total, n -> total + n * n }

    fun resembles(other: CoverAppearance): Boolean {
        // A washed-out or almost blank cover cannot establish that a new book arrived.
        if (minOf(energy, other.energy) < print.size * 9f) return true
        val threshold = .54f * sqrt(energy * other.energy)
        var upright = 0f
        var sideways = 0f
        var inverted = 0f
        var turned = 0f
        for (i in print.indices) {
            val j = (i % GRID) * GRID + GRID - 1 - i / GRID
            upright += print[i] * other.print[i]
            sideways += print[i] * other.print[j]
            inverted += print[i] * other.print[print.lastIndex - i]
            turned += print[i] * other.print[print.lastIndex - j]
        }
        return maxOf(upright, sideways, inverted, turned) >= threshold
    }

    companion object {
        private const val GRID = 18
        private const val SIZE = GRID * 4

        fun read(frame: Luma, outline: Boundary): CoverAppearance {
            val (tl, tr, br, bl) = outline.points
            val cells = FloatArray(GRID * GRID)
            val row = IntArray(SIZE)
            var brightness = 0f
            var detail = 0f
            // Perspective weights come from the intersection of the diagonals. Projecting
            // the same interior coordinates keeps a tilted copy of the same print recognizable.
            val ax = br.x - tl.x
            val ay = br.y - tl.y
            val bx = bl.x - tr.x
            val by = bl.y - tr.y
            val dx = tr.x - tl.x
            val dy = tr.y - tl.y
            val cross = ax * by - ay * bx
            val topLeft = 1f - (dx * by - dy * bx) / cross
            val bottomLeft = (dx * ay - dy * ax) / cross
            val topRight = 1f - bottomLeft
            for (y in 0 until SIZE) {
                val v = .06f + .88f * (y + .5f) / SIZE
                val c = bottomLeft * v
                var previous = 0
                for (x in 0 until SIZE) {
                    val u = .06f + .88f * (x + .5f) / SIZE
                    val a = topLeft * (1 - u - v)
                    val b = topRight * u
                    val weight = 1f / (a + b + c)
                    val px = (a * tl.x + b * tr.x + c * bl.x) * weight
                    val py = (a * tl.y + b * tr.y + c * bl.y) * weight
                    val sx = (px * frame.width).toInt().coerceIn(0, frame.width - 1)
                    val sy = (py * frame.height).toInt().coerceIn(0, frame.height - 1)
                    val value = frame.samples[sy * frame.width + sx]
                    brightness += value
                    cells[y / 4 * GRID + x / 4] += value / 16f
                    if (x > 0) detail += abs(value - previous)
                    if (y > 0) detail += abs(value - row[x])
                    previous = value
                    row[x] = value
                }
            }
            val mean = brightness / (SIZE * SIZE)
            // Mix local contrast and low frequencies to tolerate both shadows and edge jitter.
            val print = FloatArray(cells.size) { i ->
                val x = i % GRID
                val nearby = cells[i - minOf(x, 2)] + cells[i + minOf(GRID - x - 1, 2)] +
                    cells[maxOf(0, i / GRID - 2) * GRID + x] + cells[minOf(GRID - 1, i / GRID + 2) * GRID + x]
                (cells[i] - .18f * nearby - .28f * mean).coerceIn(-55f, 55f)
            }
            return CoverAppearance(mean, detail / (2 * SIZE * (SIZE - 1)), print)
        }
    }
}

/**
 * PDFasti-style elapsed-time shutter for a single cover. Only the current, raw detection can
 * arm capture. Pauses and stream loss invalidate motion evidence but retain duplicate protection.
 */
internal class AutoScanEngine {
    private var candidate: Boundary? = null
    private var candidatePrint: CoverAppearance? = null
    private var started = 0L
    private var lastFrame = 0L
    private var accepted: CoverAppearance? = null
    private var nextAllowed = 0L
    private var unidentified = false
    private var missing = 0

    fun interrupt() {
        candidate = null
        candidatePrint = null
        missing = 0
    }

    /** Called only after the manual shutter or the consumer actually accepted the pixels. */
    fun captured(now: Long, print: CoverAppearance?) {
        interrupt()
        accepted = print
        unidentified = print == null
        nextAllowed = now + 3_000
    }

    fun step(now: Long, edges: Boundary?, print: CoverAppearance?, sceneLight: Float): ScanTick {
        if (now - lastFrame !in 0L..500L) interrupt()
        lastFrame = now
        val brightness = print?.light ?: sceneLight
        val detail = print?.detail ?: 0f
        val sharp = detail >= 4.5f
        val lit = brightness in 35f..236f
        val wait = ((nextAllowed - now + 999) / 1000).coerceIn(0, 3).toInt()
        fun tick(phase: ScanPhase, elapsed: Long = 0L): ScanTick {
            val current = if (wait > 0) ScanPhase.PAUSED else phase
            return ScanTick(
                current, minOf(10, (elapsed / 100).toInt()), 10,
                sharp, lit, elapsed > 0, current == ScanPhase.CAPTURED,
                (detail / 12f).coerceIn(0f, 1f), brightness / 255f, wait,
            )
        }

        if (edges == null || print == null || !lit || !sharp || unidentified || accepted?.resembles(print) == true) {
            candidate = null
            candidatePrint = null
            missing = if (edges == null) missing + 1 else 0
            if (missing >= 3) unidentified = false
            return tick(when {
                brightness < 35f -> ScanPhase.TOO_DARK
                brightness > 236f -> ScanPhase.TOO_BRIGHT
                edges == null -> ScanPhase.FIND_EDGES
                !sharp -> ScanPhase.HOLD_STILL
                else -> ScanPhase.SAME_COVER
            })
        }
        val moves = candidate?.let { it.movement(edges) > .028f } ?: true
        if (moves || candidatePrint?.resembles(print) != true) {
            candidate = edges
            candidatePrint = print
            started = now
        }
        val elapsed = now - started
        return tick(if (elapsed >= 1_000) ScanPhase.CAPTURED else ScanPhase.STABILIZING, elapsed)
    }
}

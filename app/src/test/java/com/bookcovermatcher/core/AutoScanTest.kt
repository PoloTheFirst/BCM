// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.core

import com.bookcovermatcher.core.autoscan.AutoScanEngine
import com.bookcovermatcher.core.autoscan.Boundary
import com.bookcovermatcher.core.autoscan.Corner
import com.bookcovermatcher.core.autoscan.CoverAppearance
import com.bookcovermatcher.core.autoscan.CoverDetector
import com.bookcovermatcher.core.autoscan.Luma
import com.bookcovermatcher.core.autoscan.ScanPhase
import java.nio.ByteBuffer
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoScanTest {
    private val angled = Boundary(listOf(
        Corner(.22f, .14f), Corner(.82f, .06f), Corner(.94f, .9f), Corner(.06f, .8f),
    ))
    private val straight = Boundary(listOf(
        Corner(.13f, .08f), Corner(.87f, .08f), Corner(.87f, .92f), Corner(.13f, .92f),
    ))

    private fun scene(
        edge: Boundary, paper: Int = 210, desk: Int = 45, clutter: Boolean = false, noise: Int = 2,
    ): Luma {
        val w = 202
        val h = 274
        val random = Random(41)
        val pixels = IntArray(w * h) { i ->
            val x = (i % w + .5f) / w
            val y = (i / w + .5f) / h
            val inside = edge.points.indices.all {
                val a = edge.points[it]
                val b = edge.points[(it + 1) % 4]
                (b.x - a.x) * (y - a.y) >= (b.y - a.y) * (x - a.x)
            }
            val base = when {
                inside && x in .27f.. .69f && y in .26f.. .70f && i / w % 19 < 3 -> 120
                inside -> paper
                clutter && (x < .09f && y in .12f.. .38f || y < .04f && x in .6f.. .95f) -> 230
                else -> desk
            }
            (base + random.nextInt(-noise, noise + 1)).coerceIn(0, 255)
        }
        return Luma(pixels, w, h)
    }

    @Test fun allCornersFollowTheActualCoverRatherThanACenteredGuide() {
        for ((edge, image) in listOf(
            straight to scene(straight),
            angled to scene(angled),
            angled to scene(angled, paper = 70, desk = 211, clutter = true, noise = 6),
            straight to scene(straight, paper = 170, desk = 141, noise = 4),
        )) {
            val found = CoverDetector(image).detect()
            assertTrue("Expected $edge, found $found", found != null && found.movement(edge) < .024f)
        }
    }

    @Test fun rejectBlankFramesClippedCornersAndTextureAlone() {
        val random = Random(47)
        assertNull(CoverDetector(Luma(IntArray(256 * 256) { random.nextInt(256) }, 256, 256)).detect())
        assertNull(CoverDetector(Luma(IntArray(128 * 128) { 111 }, 128, 128)).detect())
        assertNull(CoverDetector(scene(Boundary(straight.points.map { it.copy(x = it.x + .3f) }))).detect())
    }

    @Test fun manualCornersClampToPhotoRejectCrossingsAndLeaveOriginalUntouched() {
        val initial = Boundary.FULL
        val moved = initial.adjusted(0, Corner(-.1f, .2f))
        assertEquals(Corner(0f, .2f), moved.points.first())
        assertEquals(Corner(0f, 0f), initial.points.first())
        assertEquals(moved, moved.adjusted(1, Corner(.2f, .95f)))
        assertEquals(moved, moved.adjusted(2, moved.points[3]))
        assertEquals(moved, moved.adjusted(0, Corner(Float.NaN, .4f)))
        val manual = angled.points.indices.fold(initial) { shape, i -> shape.adjusted(i, angled.points[i]) }
        assertEquals(angled, manual)
    }

    @Test fun sampledViewportRespectsOffsetsStrideAndAllFourSensorRotations() {
        val bytes = ByteBuffer.allocate(80)
        bytes.position(1)
        for (y in 0..1) for (x in 0..2) bytes.put(1 + (y + 1) * 12 + (x + 2) * 2, (y * 3 + x).toByte())
        val expected = mapOf(
            0 to listOf(0, 1, 2, 3, 4, 5), 90 to listOf(3, 0, 4, 1, 5, 2),
            180 to listOf(5, 4, 3, 2, 1, 0), 270 to listOf(2, 5, 1, 4, 0, 3),
        )
        expected.forEach { (rotation, pixels) ->
            val frame = Luma.camera(bytes, 12, 2, 2, 1, 3, 2, rotation)
            assertEquals(pixels, frame.samples.toList())
            assertEquals(if (rotation % 180 == 0) 3 else 2, frame.width)
            assertEquals(pixels.first(), Boundary.FULL.sensorPoints(rotation).first().let {
                (it.x * 2 + it.y * 3).toInt()
            })
        }
        assertEquals(1, bytes.position())
    }

    private fun print(seed: Int, exposure: Int = 0, rotated: Boolean = false): CoverAppearance {
        val random = Random(seed)
        val marks = IntArray(12 * 12) { random.nextInt(44, 198) + exposure }
        val image = Luma(IntArray(144 * 144) { i ->
            val x = i % 144 / 12
            val y = i / 144 / 12
            marks[if (rotated) (11 - x) * 12 + y else y * 12 + x]
        }, 144, 144)
        return CoverAppearance.read(image, Boundary.FULL)
    }

    @Test fun printRecognizesRotationsAndLightChangesButDistinguishesArtwork() {
        val a = print(17)
        assertTrue(a.resembles(print(17, 12)))
        assertTrue(a.resembles(print(17, 4, rotated = true)))
        assertFalse(a.resembles(print(18)))
    }

    @Test fun changingTheCameraAngleDoesNotMakeTheSameArtworkNew() {
        val random = Random(17)
        val marks = IntArray(12 * 12) { random.nextInt(44, 198) }
        // A known perspective with the top half as wide as the base.
        val edges = Boundary(listOf(Corner(.25f, 0f), Corner(.75f, 0f), Corner(1f, 1f), Corner(0f, 1f)))
        val pixels = IntArray(256 * 256) { i ->
            val x = (i % 256 + .5f) / 256
            val y = (i / 256 + .5f) / 256
            val u = (x - .25f * (1 - y)) / (.5f * (1 + y))
            val v = 2 * y / (1 + y)
            if (u >= 0 && u < 1f) marks[(v * 12).toInt() * 12 + (u * 12).toInt()] else 0
        }
        assertTrue(print(17).resembles(CoverAppearance.read(Luma(pixels, 256, 256), edges)))
    }

    @Test fun firstShotRequiresAnActualSecondOfSharpStillCover() {
        val engine = AutoScanEngine()
        val a = print(17)
        for (t in 0..900 step 100) assertFalse(engine.step(t.toLong(), angled, a, 100f).capture)
        assertTrue(engine.step(1_000, angled, a, 100f).capture)
    }

    @Test fun motionMissedEdgesChangedPrintStreamGapAndInterruptedCaptureResetDwell() {
        val a = print(17)
        for (change in 0..4) {
            val engine = AutoScanEngine()
            repeat(5) { engine.step(it * 200L, angled, a, 100f) }
            when (change) {
                0 -> engine.step(900, straight, a, 100f)
                1 -> engine.step(900, null, null, 100f)
                2 -> engine.step(900, angled, print(23), 100f)
                3 -> engine.interrupt()
            }
            assertFalse(engine.step(if (change == 4) 1_500 else 1_100, angled, a, 100f).capture)
        }
    }

    @Test fun changingTheCoverDuringThePauseDoesNotExtendTheDelay() {
        val engine = AutoScanEngine()
        val b = print(48)
        engine.captured(250, print(17))
        for (i in 0..14) {
            val tick = engine.step(250L + i * 200, angled, b, 100f)
            assertEquals(ScanPhase.PAUSED, tick.phase)
            assertFalse(tick.capture)
        }
        assertTrue(engine.step(3_250L, angled, b, 100f).capture)
    }

    @Test fun waitingLosingSightOrTurningTheSameCoverNeverAcceptsItTwice() {
        val engine = AutoScanEngine()
        engine.captured(500, print(17))
        engine.interrupt()
        repeat(25) { engine.step(500 + it * 150L, null, null, 110f) }
        val a = print(17, 4, rotated = true)
        repeat(10) {
            val tick = engine.step(5_000 + it * 200L, straight, a, 113f)
            assertEquals(ScanPhase.SAME_COVER, tick.phase)
            assertFalse(tick.capture)
        }
    }

    @Test fun unidentifiedManualShotNeedsACleanBreakBeforeAutoCanResume() {
        val engine = AutoScanEngine()
        engine.captured(30, null)
        val b = print(48)
        repeat(8) { assertFalse(engine.step(4_000 + it * 200L, straight, b, 110f).capture) }
        repeat(3) { engine.step(5_600 + it * 200L, null, null, 110f) }
        repeat(5) { assertFalse(engine.step(6_200 + it * 200L, straight, b, 110f).capture) }
        assertTrue(engine.step(7_200, straight, b, 110f).capture)
    }

    @Test fun underexposureOverexposureNoCornersAndBlankPrintAreRejectedSeparately() {
        val engine = AutoScanEngine()
        assertEquals(ScanPhase.FIND_EDGES, engine.step(0, null, null, 100f).phase)
        assertEquals(ScanPhase.TOO_DARK, engine.step(200, null, null, 10f).phase)
        assertEquals(ScanPhase.TOO_BRIGHT, engine.step(400, null, null, 249f).phase)
        val blank = CoverAppearance.read(Luma(IntArray(144 * 144) { 120 }, 144, 144), straight)
        repeat(10) {
            assertEquals(ScanPhase.HOLD_STILL, engine.step(600 + it * 200L, straight, blank, 120f).phase)
        }
    }
}

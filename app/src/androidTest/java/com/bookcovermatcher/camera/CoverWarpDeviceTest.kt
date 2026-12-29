// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.camera

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.bookcovermatcher.core.autoscan.Boundary
import com.bookcovermatcher.core.autoscan.Corner
import com.bookcovermatcher.core.vision.PixelImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic camera buffers only. Neither the camera nor a photo permission is needed. */
class CoverWarpDeviceTest {
    private val colors = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)

    private fun quadrant(x: Int, y: Int) = when {
        y < 150 -> if (x < 200) colors[0] else colors[1]
        x >= 200 -> colors[2]
        else -> colors[3]
    }

    private fun PixelImage.swatches() = listOf(
        argb[width * (height / 6) + width / 6],
        argb[width * (height / 6) + width * 5 / 6],
        argb[width * (height * 5 / 6) + width * 5 / 6],
        argb[width * (height * 5 / 6) + width / 6],
    )

    @Test fun perspectiveCropFollowsViewportRotationAndKeepsBookColors() {
        val pixels = IntArray(400 * 300) { quadrant(it % 400, it / 400) }
        val camera = Bitmap.createBitmap(pixels, 400, 300, Bitmap.Config.ARGB_8888)
        val outline = Boundary(listOf(
            Corner(.2f, .07f), Corner(.84f, .14f), Corner(.9f, .85f), Corner(.06f, .9f),
        ))
        try {
            for (turn in 0..3) {
                val result = camera.straighten(Rect(40, 30, 360, 270), turn * 90, outline)
                assertEquals(List(4) { colors[(it + 4 - turn) % 4] }, result.swatches())
                assertTrue((result.width > result.height) == (turn % 2 == 0))
            }
        } finally {
            camera.recycle()
        }
    }

    @Test fun intentionalWholeFrameExcludesSensorMargins() {
        val pixels = IntArray(400 * 300) {
            if (it % 400 in 60 until 340 && it / 400 in 50 until 250) Color.CYAN else Color.BLACK
        }
        val camera = Bitmap.createBitmap(pixels, 400, 300, Bitmap.Config.ARGB_8888)
        try {
            val result = camera.straighten(Rect(60, 50, 340, 250), 90, Boundary.FULL)
            assertEquals(200, result.width)
            assertEquals(280, result.height)
            assertEquals(Color.CYAN, result.argb.first())
            assertEquals(Color.CYAN, result.argb.last())
        } finally {
            camera.recycle()
        }
    }
}

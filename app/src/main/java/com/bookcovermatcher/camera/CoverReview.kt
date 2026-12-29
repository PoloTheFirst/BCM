// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.camera

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import com.bookcovermatcher.core.autoscan.Boundary
import com.bookcovermatcher.core.autoscan.CoverDetector
import com.bookcovermatcher.core.autoscan.Luma
import com.bookcovermatcher.core.vision.PixelImage
import com.bookcovermatcher.vision.AndroidImageCodec
import kotlin.math.hypot
import kotlin.math.roundToInt

internal class CoverReview(val image: PixelImage, val name: String, val corners: Boundary?) {
    fun straighten(crop: Boundary): PixelImage {
        if (crop == Boundary.FULL) return image
        val bitmap = Bitmap.createBitmap(image.argb, image.width, image.height, Bitmap.Config.ARGB_8888)
        return try {
            bitmap.straighten(Rect(0, 0, image.width, image.height), 0, crop)
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        fun fromPhoto(image: PixelImage, name: String): CoverReview =
            CoverReview(image, name, CoverDetector(Luma.photo(image)).detect())
    }
}

/** Map all four corners directly from sensor pixels. No intermediate rotated bitmap or color filter. */
internal fun Bitmap.straighten(crop: Rect, rotation: Int, boundary: Boundary): PixelImage {
    val points = boundary.sensorPoints(rotation)
    val source = FloatArray(8)
    points.forEachIndexed { index, corner ->
        source[index * 2] = crop.left + corner.x * crop.width()
        source[index * 2 + 1] = crop.top + corner.y * crop.height()
    }
    fun side(i: Int, j: Int) = hypot(source[i] - source[j], source[i + 1] - source[j + 1])
    val idealWidth = maxOf(side(0, 2), side(6, 4))
    val idealHeight = maxOf(side(0, 6), side(2, 4))
    val scale = minOf(1f, AndroidImageCodec.OCR_MAX_EDGE / maxOf(idealWidth, idealHeight))
    val w = (idealWidth * scale).roundToInt().coerceAtLeast(1)
    val h = (idealHeight * scale).roundToInt().coerceAtLeast(1)
    val target = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat())
    val warp = Matrix()
    check(warp.setPolyToPoly(source, 0, target, 0, 4)) { "Could not straighten. Use the full frame." }
    val output = createBitmap(w, h)
    return try {
        Canvas(output).drawBitmap(this, warp, Paint(Paint.FILTER_BITMAP_FLAG))
        AndroidImageCodec.toPixelImage(output)
    } finally {
        output.recycle()
    }
}

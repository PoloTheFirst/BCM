// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp

/** The plugin ID stays stable if the display name or language changes. */
internal enum class PluginArt(val id: String) {
    MARKET("bcm.marketplace"),
    PHOTO("bcm.reverse-image-discovery"),
    DOWNLOAD("bcm.dlsite"),
    SHELF("bcm.ordinary-library"),
    TOTE("bcm.doujin-shop"),
    ARCHIVE("bcm.explicit-database"),
    DEMO("bcm.demo"),
    PLUGIN("");

    companion object {
        fun forId(id: String) = entries.firstOrNull { it.id == id } ?: PLUGIN
    }
}

/** Original 48-unit drawings. The adjacent switch supplies the accessible name and checked state. */
@Composable
internal fun PluginIllustration(art: PluginArt, modifier: Modifier = Modifier) {
    val palette = MaterialTheme.colorScheme
    val ink = palette.onSurface
    val paper = palette.surfaceContainerLowest
    val rose = palette.primary
    val blush = palette.primaryContainer
    val gold = palette.tertiary
    val honey = palette.tertiaryContainer
    val apricot = palette.secondaryContainer
    Canvas(modifier) {
        scale(size.minDimension / 48f, pivot = Offset.Zero) {
            fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Color = ink, width: Float = 1.8f) {
                drawLine(color, Offset(x1, y1), Offset(x2, y2), width, StrokeCap.Round)
            }
            fun shape(fill: Color?, edge: Color? = ink, width: Float = 1.8f, path: Path.() -> Unit) {
                val contour = Path().apply(path)
                if (fill != null) drawPath(contour, fill)
                if (edge != null) drawPath(contour, edge,
                    style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            fun panel(x: Float, y: Float, w: Float, h: Float, fill: Color, radius: Float = 2.5f) {
                val corner = CornerRadius(radius)
                drawRoundRect(fill, Offset(x, y), Size(w, h), corner)
                drawRoundRect(ink, Offset(x, y), Size(w, h), corner, style = Stroke(1.8f))
            }
            fun glint(x: Float, y: Float, r: Float, color: Color = gold) {
                shape(color, null) {
                    moveTo(x, y-r)
                    quadraticTo(x+r*.16f, y-r*.16f, x+r, y)
                    quadraticTo(x+r*.16f, y+r*.16f, x, y+r)
                    quadraticTo(x-r*.16f, y+r*.16f, x-r, y)
                    quadraticTo(x-r*.16f, y-r*.16f, x, y-r)
                    close()
                }
            }
            fun medallion(x: Float, y: Float, radius: Float, fill: Color) {
                drawCircle(fill, radius, Offset(x, y))
                drawCircle(ink, radius, Offset(x, y), style = Stroke(1.9f))
            }

            val wash = when (art) {
                PluginArt.PHOTO, PluginArt.TOTE -> honey
                PluginArt.SHELF, PluginArt.ARCHIVE -> blush
                else -> apricot
            }
            drawCircle(lerp(paper, wash, .64f), 22f, Offset(24f, 24f))
            when (art) {
                PluginArt.MARKET -> {
                    panel(8f, 18f, 32f, 22f, paper, 3f)
                    panel(13f, 26f, 9f, 14f, apricot, 1.4f)
                    drawCircle(rose, 1.2f, Offset(19f, 33f))
                    panel(26f, 26f, 10f, 8f, honey, 1.4f)
                    line(31f, 26f, 31f, 34f, ink, 1.4f)
                    for (i in 0..4) {
                        val x = 5f + i * 7.6f
                        val a = 10f + i * 5.6f
                        shape(if (i % 2 == 0) rose else blush, ink, 1.45f) {
                            moveTo(a, 9f); lineTo(a+5.6f, 9f); lineTo(x+7.6f, 18f)
                            cubicTo(x+7.6f, 24f, x, 24f, x, 18f); close()
                        }
                    }
                    line(7f, 40f, 41f, 40f)
                    glint(40f, 7f, 4.7f)
                }
                PluginArt.PHOTO -> {
                    rotate(-10f, Offset(21f, 21f)) {
                        panel(7f, 8f, 28f, 30f, paper)
                        panel(11f, 12f, 20f, 19f, apricot, 1.4f)
                        drawCircle(gold, 2.5f, Offset(17f, 17f))
                        shape(blush, ink, 1.5f) {
                            moveTo(11f, 26f); lineTo(16f, 21f); lineTo(20f, 24f)
                            lineTo(26f, 17f); lineTo(31f, 23f); lineTo(31f, 31f); lineTo(11f, 31f); close()
                        }
                    }
                    line(35f, 34f, 41f, 41f, ink, 5f)
                    line(36f, 35f, 41f, 40f, rose, 2f)
                    medallion(30f, 28f, 9f, paper)
                    glint(30f, 28f, 6.7f, rose)
                    glint(38f, 11f, 4.7f)
                }
                PluginArt.DOWNLOAD -> {
                    panel(9f, 6f, 26f, 34f, blush, 4f)
                    line(15f, 7f, 15f, 33f, rose, 1.6f)
                    panel(9f, 33f, 26f, 7f, paper, 3.4f)
                    line(14f, 36.5f, 29f, 36.5f, gold, 1.3f)
                    line(20f, 13f, 30f, 13f, rose, 2.3f)
                    line(20f, 17f, 26f, 17f, rose, 1.6f)
                    medallion(32f, 31f, 11f, rose)
                    val light = palette.onPrimary
                    line(32f, 24.5f, 32f, 33f, light, 2.4f)
                    line(28f, 29.5f, 32f, 33.5f, light, 2.4f)
                    line(36f, 29.5f, 32f, 33.5f, light, 2.4f)
                    line(27.5f, 37f, 36.5f, 37f, light, 1.8f)
                }
                PluginArt.SHELF -> {
                    panel(7f, 11f, 9f, 27f, honey, 2f)
                    panel(16f, 6f, 9f, 32f, paper, 2f)
                    line(8f, 17f, 15f, 17f, gold)
                    line(8f, 32f, 15f, 32f, gold)
                    glint(20.5f, 19f, 4f, rose)
                    line(17f, 10f, 24f, 10f, rose, 1.25f)
                    line(17f, 33f, 24f, 33f, rose, 1.25f)
                    rotate(-17f, Offset(34f, 37f)) {
                        panel(33f, 10f, 8.5f, 27f, blush, 1.8f)
                        line(34f, 15f, 40.5f, 15f, rose)
                        line(34f, 31f, 40.5f, 31f, rose)
                    }
                    line(5f, 39f, 43f, 39f, ink, 2.5f)
                }
                PluginArt.TOTE -> {
                    shape(null, ink, 2.2f) {
                        moveTo(17f, 18f); cubicTo(16f, 1f, 32f, 1f, 31f, 18f)
                    }
                    shape(paper) {
                        moveTo(10f, 15f); lineTo(37f, 15f); lineTo(41f, 37f)
                        quadraticTo(42f, 41f, 37f, 41f); lineTo(10f, 41f)
                        quadraticTo(6f, 41f, 7f, 37f); close()
                    }
                    shape(apricot, ink, 1.45f) {
                        moveTo(33f, 15f); lineTo(37f, 15f); lineTo(41f, 38f)
                        quadraticTo(41f, 41f, 37f, 41f); lineTo(35f, 41f); close()
                    }
                    for (x in listOf(17f, 29f)) drawCircle(gold, 1.6f, Offset(x, 18f))
                    for (i in 0..4) rotate(i * 72f, Offset(22f, 29f)) {
                        shape(rose, null) {
                            moveTo(22f, 29f)
                            cubicTo(15f, 23f, 20f, 18f, 22f, 22f)
                            cubicTo(24f, 18f, 29f, 23f, 22f, 29f)
                        }
                    }
                    drawCircle(honey, 2f, Offset(22f, 29f))
                    glint(39f, 11f, 4f)
                }
                PluginArt.ARCHIVE -> {
                    for (i in 2 downTo 0) {
                        val y = 11f + 8f*i
                        shape(if (i == 1) apricot else paper) {
                            moveTo(7f, y); lineTo(7f, y+8f)
                            cubicTo(7f, y+15f, 36f, y+15f, 36f, y+8f)
                            lineTo(36f, y); close()
                        }
                        drawCircle(rose, 1.45f, Offset(13f, y+7.5f))
                    }
                    drawOval(honey, Offset(7f, 6f), Size(29f, 10f))
                    drawOval(ink, Offset(7f, 6f), Size(29f, 10f), style = Stroke(1.8f))
                    shape(null, ink, 2.7f) {
                        moveTo(29f, 30f); lineTo(29f, 26f)
                        cubicTo(29f, 19f, 39f, 19f, 39f, 26f); lineTo(39f, 30f)
                    }
                    panel(26f, 29f, 16f, 13f, rose, 3f)
                    drawCircle(palette.onPrimary, 2f, Offset(34f, 34f))
                    line(34f, 34f, 34f, 38f, palette.onPrimary, 2f)
                }
                PluginArt.DEMO -> {
                    rotate(8f, Offset(24f, 24f)) {
                        panel(7f, 10f, 34f, 27f, paper, 3f)
                        glint(17f, 23f, 8f, rose)
                        line(27f, 17f, 35f, 17f)
                        line(27f, 23f, 35f, 23f)
                        line(27f, 29f, 32f, 29f, gold)
                    }
                }
                PluginArt.PLUGIN -> {
                    shape(blush) {
                        moveTo(9f, 12f); lineTo(19f, 12f)
                        cubicTo(15f, 1f, 32f, 1f, 28f, 12f)
                        lineTo(37f, 12f); lineTo(37f, 21f)
                        cubicTo(47f, 17f, 47f, 34f, 37f, 30f)
                        lineTo(37f, 39f); lineTo(28f, 39f)
                        cubicTo(32f, 28f, 15f, 28f, 19f, 39f)
                        lineTo(9f, 39f); close()
                    }
                    glint(21f, 22f, 6f, rose)
                }
            }
        }
    }
}

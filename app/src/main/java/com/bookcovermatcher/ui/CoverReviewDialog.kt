// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookcovermatcher.camera.CoverReview
import com.bookcovermatcher.core.autoscan.Boundary
import com.bookcovermatcher.core.autoscan.Corner
import com.bookcovermatcher.core.vision.PixelImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

private enum class PhotoMode { ORIGINAL, CROP, ADJUST }
private val cornerNames = listOf("Top left", "Top right", "Bottom right", "Bottom left")
private val saveCorners = Saver<Boundary, FloatArray>(
    save = { outline -> outline.points.flatMap { listOf(it.x, it.y) }.toFloatArray() },
    restore = { values -> Boundary(List(4) { Corner(values[it * 2], values[it * 2 + 1]) }) },
)

private class ReviewFrame(val image: PixelImage) {
    val bitmap = Bitmap.createBitmap(image.argb, image.width, image.height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** A digital cover may contain its own decorative border. Never commit an inferred crop silently. */
@Composable
internal fun CoverReviewDialog(pending: StateFlow<CoverReview?>, finish: (PixelImage?) -> Unit) {
    val request by pending.collectAsStateWithLifecycle()
    val review = request ?: return
    val initial = review.corners ?: Boundary.FULL
    var mode by rememberSaveable(review) { mutableStateOf(PhotoMode.ORIGINAL) }
    var corners by rememberSaveable(review, stateSaver = saveCorners) { mutableStateOf(initial) }
    var active by rememberSaveable(review) { mutableStateOf(0) }
    val editing = mode == PhotoMode.ADJUST
    var expanded by rememberSaveable(review) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    LaunchedEffect(expanded, mode) {
        // Wait for the expanded controls to be measured before scrolling to the sliders.
        withFrameNanos { }
        scroll.scrollTo(if (editing && expanded) scroll.maxValue else 0)
    }
    val crop = if (mode == PhotoMode.CROP) corners else null
    // Moving a corner redraws only the overlay. Apply the warp on demand for the preview.
    val preview by key(review, crop) {
        produceState<Result<ReviewFrame>?>(null) {
            value = withContext(Dispatchers.Default) {
                try {
                    Result.success(ReviewFrame(if (crop == null) review.image else review.straighten(crop)))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
        }
    }
    val shown = preview?.getOrNull()
    AlertDialog(
        onDismissRequest = { finish(null) },
        title = { Text("Check cover edges") },
        text = {
            Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().height(234.dp).padding(WorkspaceSpacing.content), contentAlignment = Alignment.Center) {
                    when {
                        shown != null -> {
                            val modifier = Modifier.aspectRatio(shown.image.width.toFloat() / shown.image.height)
                            Image(
                                shown.bitmap, if (crop == null) "Original photo" else "Straightened cover",
                                modifier = if (editing) modifier.adjustableEdges(corners, active, { active = it }, { corners = it })
                                    else modifier,
                            )
                        }
                        preview?.isFailure == true -> Text("Couldn’t prepare the preview. Try the original image.")
                        else -> Text("Preparing preview…")
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(mode == PhotoMode.ORIGINAL, { mode = PhotoMode.ORIGINAL }, { Text("Original") },
                        Modifier.heightIn(min = 48.dp))
                    if (corners != Boundary.FULL) {
                        FilterChip(mode == PhotoMode.CROP, { mode = PhotoMode.CROP }, { Text("Straighten") },
                            Modifier.heightIn(min = 48.dp))
                    }
                    FilterChip(editing, { mode = PhotoMode.ADJUST }, { Text("Adjust") }, Modifier.heightIn(min = 48.dp))
                }
                if (editing) {
                    Text("Drag a corner to the edge of the book.", style = MaterialTheme.typography.bodyMedium)
                    CornerControls(corners, active, { active = it }, { corners = it }, { corners = initial },
                        expanded, { expanded = !expanded })
                } else {
                    Text(
                        when {
                            crop != null -> "Check that the title and artwork are inside the crop."
                            corners == Boundary.FULL -> "Keep the full image or adjust the four corners."
                            else -> "Keep the full image or preview the straightened cover."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (editing) mode = PhotoMode.CROP else shown?.let { finish(it.image) } },
                enabled = shown != null && (!editing || corners != Boundary.FULL),
            ) {
                Text(when (mode) {
                    PhotoMode.ADJUST -> "Preview crop"
                    PhotoMode.CROP -> "Use crop"
                    PhotoMode.ORIGINAL -> "Use original"
                })
            }
        },
        dismissButton = { TextButton(onClick = { finish(null) }) { Text("Cancel") } },
    )
}

@Composable
private fun Modifier.adjustableEdges(
    edges: Boundary, selected: Int, select: (Int) -> Unit, change: (Boundary) -> Unit,
): Modifier {
    val latest by rememberUpdatedState(edges)
    val accent = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.surfaceBright
    return drawWithContent {
        drawContent()
        drawGuide(edges, accent, outline)
        val corner = edges.points[selected]
        val at = Offset(corner.x * size.width, corner.y * size.height)
        drawCircle(outline, 11.dp.toPx(), at)
        drawCircle(accent, 8.dp.toPx(), at)
    }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val start = latest
            fun position(index: Int) = start.points[index].let { Offset(it.x * size.width, it.y * size.height) }
            val index = start.points.indices.minBy { (position(it) - down.position).getDistance() }
            val offset = position(index) - down.position
            if (offset.getDistance() > 30.dp.toPx()) return@awaitEachGesture
            select(index)
            down.consume()
            while (true) {
                val event = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                event.consume()
                if (!event.pressed) break
                val point = event.position + offset
                change(latest.adjusted(index, Corner(point.x / size.width, point.y / size.height)))
            }
        }
    }
}

/** Non-drag alternative, also useful when a finger would hide a small cover. */
@Composable
private fun CornerControls(
    edges: Boundary, active: Int, select: (Int) -> Unit, change: (Boundary) -> Unit, reset: () -> Unit,
    expanded: Boolean, toggle: () -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = toggle) { Text(if (expanded) "Hide sliders" else "Use sliders") }
        TextButton(onClick = reset) { Text("Reset corners") }
    }
    if (!expanded) return
    val corner = edges.points[active]
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        cornerNames.forEachIndexed { index, name ->
            FilterChip(active == index, { select(index) }, { Text(name) }, Modifier.heightIn(min = 48.dp))
        }
    }
    for (horizontal in listOf(true, false)) {
        val axis = if (horizontal) "Across" else "Down"
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(axis, style = MaterialTheme.typography.labelLarge)
            val current = if (horizontal) corner.x else corner.y
            fun move(target: Float): Boolean {
                val moved = if (horizontal) corner.copy(x = target) else corner.copy(y = target)
                val next = edges.adjusted(active, moved)
                if (next == edges) return false
                change(next)
                return true
            }
            Slider(
                value = current,
                onValueChange = { move(it) },
                // Expose the label, range and command together even when Material splits the
                // label and the draggable thumb into different accessibility nodes.
                modifier = Modifier.weight(1f).clearAndSetSemantics {
                    contentDescription = "${cornerNames[active]}, $axis"
                    progressBarRangeInfo = ProgressBarRangeInfo(current, 0f..1f)
                    setProgress { move(it) }
                },
            )
        }
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.camera

import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.core.vision.PixelImage
import com.bookcovermatcher.ui.CoverReviewDialog
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exercise the no-detection path with a synthetic image and no provider access. */
class CoverReviewDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun nodes(
        node: AccessibilityNodeInfo? = instrumentation.uiAutomation.rootInActiveWindow,
    ): Sequence<AccessibilityNodeInfo> = sequence {
        if (node != null) {
            yield(node)
            repeat(node.childCount) { yieldAll(nodes(node.getChild(it))) }
        }
    }

    private fun await(label: String, ready: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 12_000
        while (!ready()) {
            check(SystemClock.uptimeMillis() < deadline) { "Waiting for $label" }
            SystemClock.sleep(100)
        }
    }

    private fun tap(label: String) = await(label) {
        val text = nodes().firstOrNull { it.text?.toString() == label }
        val button = generateSequence(text) { it.parent }.firstOrNull { it.isClickable && it.isEnabled }
        button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    @Test fun fullPhotoAndManualCropRemainSeparate() {
        val original = PixelImage(IntArray(200 * 180) {
            if (it % 200 < 30) Color.RED else Color.BLUE
        }, 200, 180)
        val pending = MutableStateFlow<CoverReview?>(CoverReview(original, "sample.png", null))
        val accepted = AtomicReference<PixelImage?>()
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.onActivity { activity ->
                activity.setContent {
                    MaterialTheme {
                        CoverReviewDialog(pending) {
                            pending.value = null
                            accepted.set(it)
                        }
                    }
                }
            }
            tap("Use original")
            await("original accepted") { accepted.get() != null }
            assertSame(original, accepted.get())
            await("review closed") { nodes().none { it.text?.toString() == "Check cover edges" } }
            accepted.set(null)
            pending.value = CoverReview(original, "sample.png", null)
            tap("Adjust")
            tap("Use sliders")
            await("horizontal adjustment") {
                val slider = nodes().firstOrNull {
                    it.rangeInfo != null && it.contentDescription?.toString()?.contains("Across") == true
                } ?: return@await false
                val target = Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, .36f) }
                slider.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id, target)
            }
            tap("Preview crop")
            tap("Use crop")
            await("corrected image accepted") { accepted.get() != null }
            val result = requireNotNull(accepted.get())
            assertTrue(result.argb[12 * result.width + 12] == Color.BLUE)
            assertTrue(original.argb[12 * original.width + 12] == Color.RED)
        }
    }
}

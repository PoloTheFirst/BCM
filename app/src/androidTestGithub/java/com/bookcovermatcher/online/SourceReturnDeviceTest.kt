// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.ui.ImageSearchActions
import org.junit.Assert.*
import org.junit.Test

class SourceReturnDeviceTest {
    private val test = InstrumentationRegistry.getInstrumentation()
    private val context = test.targetContext

    private fun nodes(node: AccessibilityNodeInfo? = test.uiAutomation.rootInActiveWindow): Sequence<AccessibilityNodeInfo> = sequence {
        if (node != null) {
            yield(node)
            repeat(node.childCount) { yieldAll(nodes(node.getChild(it))) }
        }
    }

    private fun await(label: String, ready: () -> Boolean) {
        val until = SystemClock.uptimeMillis() + 12_000
        while (!ready()) {
            check(SystemClock.uptimeMillis() < until) { "Waiting for $label" }
            SystemClock.sleep(100)
        }
    }

    private fun button(label: String): AccessibilityNodeInfo? {
        val text = nodes().firstOrNull { it.text?.toString() == label }
        return generateSequence(text) { it.parent }.firstOrNull { it.isClickable }
    }

    @Test fun imageActionsKeepSeparateTouchTargetsAtTwoWidths() {
        val width = mutableStateOf(240.dp)
        val density = context.resources.displayMetrics.density
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MaterialTheme { Box(Modifier.width(width.value)) { ImageSearchActions(true) {} } }
                }
            }
            var previous = 0
            for (size in listOf(240.dp, 420.dp)) {
                width.value = size
                await("separate Lens controls at $size") {
                    val lens = button("Search with Google Lens") ?: return@await false
                    val other = button("Choose another image search app") ?: return@await false
                    val a = Rect().also { lens.getBoundsInScreen(it) }
                    val b = Rect().also { other.getBoundsInScreen(it) }
                    val ok = a.width() > previous && b.top - a.bottom >= 11 * density &&
                        minOf(a.height(), b.height()) >= 47 * density
                    if (ok) previous = a.width()
                    ok
                }
            }
        }
    }

    @Test fun shareRequiresConfirmationOnColdAndWarmReturn() {
        fun share(url: String) = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            setPackage(context.packageName)
            putExtra(Intent.EXTRA_TEXT, "Book title\n$url")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val first = "https://first.example.org/one"
        val second = "https://second.example.org/two"
        ActivityScenario.launch<MainActivity>(share(first)).use { scenario ->
            await("cold preview") { nodes().any { it.text?.toString() == first } }
            scenario.onActivity { it.startActivity(share(second)) }
            await("warm preview") { nodes().any { it.text?.toString() == second } }
            scenario.onActivity {
                assertTrue(ViewModelProvider(it)[MainViewModel::class.java].online.ui.value.reverse.candidates.isEmpty())
            }
            await("explicit acceptance") {
                (button("Add to review") ?: button("Turn on and add"))?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            }
            await("dialog closed") { nodes().none { it.text?.toString() == "Review shared source" } }
            scenario.onActivity {
                val vm = ViewModelProvider(it)[MainViewModel::class.java]
                val candidate = vm.online.ui.value.reverse.candidates.single()
                assertEquals(second, candidate.sourceUrl)
                assertNull(candidate.imageUrl)
            }
        }
    }
}

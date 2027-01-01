// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.CommentsSection
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.WorkbookCommentsController
import com.bookcovermatcher.core.excel.comments.*
import com.bookcovermatcher.ui.theme.BookCoverTheme
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt

/** Synthetic card only. Never open a real workbook, dispatch a URL or edit the row. */
class CatalogueTitleDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val title = "Travel sketchbook"
    private val table = CatalogueTable(
        "LIST", 0, listOf(CatalogueField("ブック名", 0, 3)),
        listOf(CatalogueRecord(131, listOf(title), links = mapOf(
            3 to CellLink("https://shop.example.org/item/5?private=1", display = "other.example"),
        ))),
    )
    private val analysis = WorkbookAnalysis(
        emptyList(), listOf(table), emptyList(), ImageCoverage(1, 0, 0, 0), emptyList(),
    )

    private fun tree(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        repeat(node.childCount) { node.getChild(it)?.let { child -> yieldAll(tree(child)) } }
    }

    private fun nodes() = inst.uiAutomation.rootInActiveWindow
        ?.takeIf { it.packageName == inst.targetContext.packageName }
        ?.let { tree(it).toList() }.orEmpty()

    private fun visible(label: String, clickable: Boolean = false): AccessibilityNodeInfo {
        repeat(80) {
            // The closing dialog briefly contains the same text as the interactive title behind it.
            for (node in nodes()) {
                if (!node.isVisibleToUser || node.text?.toString() != label) continue
                if (!clickable) return node
                generateSequence(node) { it.parent }.firstOrNull {
                    it.isVisibleToUser && it.isEnabled && it.isClickable
                }?.let { return it }
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("Missing visible label: $label")
    }

    private fun button(label: String) = visible(label, clickable = true)

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("titleProof") != "true") return
        inst.waitForIdleSync()
        val dir = File(inst.targetContext.cacheDir, "title-proof").apply { mkdirs() }
        val bitmap = requireNotNull(inst.uiAutomation.takeScreenshot())
        try {
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun checkCard(dark: Boolean, scale: Float) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                        BookCoverTheme(darkTheme = dark) {
                            val scope = rememberCoroutineScope()
                            val controller = remember {
                                WorkbookCommentsController(activity, scope).apply {
                                    showSection(CommentsSection.CATALOGUE)
                                }
                            }
                            val state by controller.ui.collectAsState()
                            Surface(Modifier.systemBarsPadding()) {
                                CatalogueBrowser(state.copy(analysis = analysis), controller) { _, _ ->
                                    error("A title tap must never edit the row")
                                }
                                CellPeekDialog(state, controller)
                            }
                        }
                    }
                }
            }
            val theme = (if (dark) "dark" else "light") + if (scale > 1f) "-large" else ""
            val link = button(title)
            capture("$theme-card")
            val bounds = Rect().also { link.getBoundsInScreen(it) }
            val minimum = (48 * inst.targetContext.resources.displayMetrics.density).roundToInt()
            assertTrue("Linked title bounds $bounds", bounds.width() >= minimum && bounds.height() >= minimum)
            assertTrue(link.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            visible("LIST!D132")
            visible("Source · shop.example.org")
            val actions = listOf("Copy", "Open Link", "Back").map { label ->
                val node = button(label)
                Rect().also { node.getBoundsInScreen(it) }
            }
            val gap = (12 * inst.targetContext.resources.displayMetrics.density).roundToInt()
            assertTrue("Cell actions $actions", actions.all { it.height() >= minimum && it.width() >= minimum })
            assertTrue("Cell action gaps $actions", actions.zipWithNext().all { (a, b) -> b.top - a.bottom >= gap - 1 })
            capture("$theme-preview")
            val labels = nodes().flatMap { listOfNotNull(it.text, it.contentDescription) }
            assertFalse(labels.any { it.contains("private=1") || it.contains("other.example") })
            assertTrue(button("Back").performAction(AccessibilityNodeInfo.ACTION_CLICK))
            button(title)
        }
    }

    @Test fun lightLinkedTitle() = checkCard(dark = false, scale = 1f)
    @Test fun darkLinkedTitle() = checkCard(dark = true, scale = 1f)
    @Test fun lightLinkedTitleLargeText() = checkCard(dark = false, scale = 1.5f)
    @Test fun darkLinkedTitleLargeText() = checkCard(dark = true, scale = 1.5f)
}

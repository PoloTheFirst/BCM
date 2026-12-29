// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.WorkbookRecordUi
import com.bookcovermatcher.core.excel.CatalogueBounds
import com.bookcovermatcher.core.excel.CellRange
import com.bookcovermatcher.core.excel.RecordSheet
import com.bookcovermatcher.core.excel.comments.CatalogueField
import com.bookcovermatcher.core.excel.comments.SheetRef
import com.bookcovermatcher.data.RemoteOrigin
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.StagedWorkbook
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.ui.theme.BookCoverTheme
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

/** In-memory inputs and inert review callbacks. The staged file is never created or opened. */
class RecordFieldListDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val file = SavedWorkbook(
        "sample", "Sample.xlsm", "Sample.xlsm", "xlsm", "sample.xlsm", 1, "a".repeat(64), 0, null, false,
        origin = WorkbookOrigin.GOOGLE_DRIVE, remote = RemoteOrigin("sample"),
    )
    private val sheet = RecordSheet(
        SheetRef("Books", "xl/worksheets/sheet1.xml"), 0, 128,
        listOf(
            CatalogueField("Date", 0, 2), CatalogueField("Title", 1, 4), CatalogueField("Author", 2, 6),
            CatalogueField("Circle", 3, 9), CatalogueField("Price", 4, 11), CatalogueField("URL", 5, 14),
            CatalogueField("Notes", 6, 27), CatalogueField("Total", 7, 29),
        ), false, bounds = CatalogueBounds(CellRange(0, 127, 2, 29), mapOf(29 to "1+1")),
    )
    private val initial = mapOf(2 to "2026", 4 to "Night harbor", 6 to "Rin", 11 to "600", 14 to "sample")
    private val draft = WorkbookRecordUi(
        StagedWorkbook(File(file.fileName), file.displayName, file.sizeBytes, file.sha256), "Sample copy.xlsm",
        sheets = listOf(sheet), drafts = mapOf(0 to initial), linked = file, cover = null, progress = null,
    )

    private fun tree(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        repeat(node.childCount) { node.getChild(it)?.let { child -> yieldAll(tree(child)) } }
    }

    private fun nodes() = inst.uiAutomation.rootInActiveWindow?.takeIf { it.packageName == inst.targetContext.packageName }
        ?.let { tree(it).filter { node -> node.isVisibleToUser }.toList() }.orEmpty()

    private fun find(label: String, scroll: Boolean = false): AccessibilityNodeInfo {
        repeat(40) { attempt ->
            val all = nodes()
            all.firstOrNull { it.text?.toString() == label }?.let { return it }
            if (scroll && attempt % 6 == 5) {
                all.firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            }
            SystemClock.sleep(80)
        }
        throw AssertionError("Missing form label $label")
    }

    private fun control(label: String) = generateSequence(find(label)) { it.parent }.first { it.isClickable && it.isEnabled }
    private fun click(label: String) {
        assertTrue(label, control(label).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        inst.waitForIdleSync()
    }

    private fun editors(count: Int): List<AccessibilityNodeInfo> {
        repeat(32) {
            val fields = nodes().filter { it.isEditable }
            if (fields.size == count) return fields.sortedBy { node -> Rect().also { node.getBoundsInScreen(it) }.top }
            SystemClock.sleep(80)
        }
        throw AssertionError("Expected $count editable fields")
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("fieldProof") != "true") return
        SystemClock.sleep(350)
        val dir = File(inst.targetContext.cacheDir, "field-proof").apply { mkdirs() }
        val bitmap = requireNotNull(inst.uiAutomation.takeScreenshot())
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun render(
        screen: ActivityScenario<MainActivity>, width: Int, height: Int, scale: Float,
        content: @Composable () -> Unit,
    ) {
        screen.onActivity { activity ->
            activity.setContent {
                BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                    val density = minOf(constraints.maxWidth.toFloat() / width, constraints.maxHeight.toFloat() / height)
                    CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                        BookCoverTheme(darkTheme = scale > 1f) {
                            Surface(Modifier.size(width.dp, height.dp)) { content() }
                        }
                    }
                }
            }
        }
        inst.waitForIdleSync()
    }

    @Test fun typingKeepsTheEditorAndReviewUsesOriginalColumnNumbers() {
        var current by mutableStateOf(draft)
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            render(screen, 420, 860, 1f) {
                if (current.cloudReview) {
                    WorkbookUpdateReview(current, {}, {}, {}) { fail("Inert form cannot submit") }
                } else RecordFieldList(current, { column, value ->
                    current = current.copy(drafts = mapOf(0 to (current.values + (column to value))))
                }, Modifier.fillMaxSize())
            }
            find("Unfilled (2)")
            editors(7)
            capture("all")
            click("Unfilled (2)")
            assertTrue(editors(3).first().text.toString().contains("Night harbor"))
            for ((index, text) in listOf("H", "Harbor Press").withIndex()) {
                val field = editors(3)[1]
                assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                }))
                inst.waitForIdleSync()
                if (index == 0) find("Unfilled (1)")
                assertEquals(initial + (9 to text), current.values)
            }
            capture("unfilled")
            click("All fields")
            assertTrue(editors(7).any { it.text.toString().contains("Harbor Press") })
            click("Unfilled (1)")
            editors(2)
            screen.onActivity { current = current.copy(cloudReview = true) }
            find("E129 · Title")
            find("G129 · Author")
            find("J129 · Circle", scroll = true)
            find("Harbor Press", scroll = true)
            assertEquals(initial + (9 to "Harbor Press"), current.values)
        }
    }

    @Test fun largeTypeKeepsCoverActionsApart() {
        val bitmap = Bitmap.createBitmap(40, 56, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(82, 116, 144)) }
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bitmap.recycle()
        val covered = draft.copy(cover = bytes)
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            render(screen, 320, 760, 1.5f) {
                RecordFieldList(covered, { _, _ -> }, Modifier.fillMaxSize()) { RecordCoverCard(covered, {}, {}) }
            }
            val change = Rect().also { control("Change photo").getBoundsInScreen(it) }
            val remove = Rect().also { control("Remove cover").getBoundsInScreen(it) }
            assertTrue("Cover controls need visible separation", change.bottom < remove.top || change.right < remove.left)
            capture("cover-large-type")
        }
    }
}

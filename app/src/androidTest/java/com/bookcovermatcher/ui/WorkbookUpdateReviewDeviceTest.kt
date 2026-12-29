// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.graphics.Bitmap
import android.graphics.Rect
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
import com.bookcovermatcher.AfterSaveAction
import com.bookcovermatcher.ExistingRecordDraft
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.WorkbookRecordUi
import com.bookcovermatcher.core.excel.RecordSheet
import com.bookcovermatcher.core.excel.comments.CatalogueField
import com.bookcovermatcher.core.excel.comments.SheetRef
import com.bookcovermatcher.data.LocalOrigin
import com.bookcovermatcher.data.RemoteOrigin
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.StagedWorkbook
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import com.bookcovermatcher.ui.theme.BookCoverTheme
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/** Render the actual review with inert callbacks. No picker, storage provider or writer is attached. */
class WorkbookUpdateReviewDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val approval = "Include these rows in the table"
    private val view = "View saved row"
    private val gallery = "Choose next image"
    private val camera = "Scan next cover"
    private val access = "BCM can reuse access to this workbook for up to 10 minutes."
    private val filename = "Sample 同人誌.xlsm"
    private val file = SavedWorkbook("sample", filename, filename, "xlsm", "sample.xlsm", 1, "a".repeat(64), 0, null, false,
        origin = WorkbookOrigin.GOOGLE_DRIVE, remote = RemoteOrigin("sample", accountKey = SelectedDriveFile.GRANT_KEY))
    private val draft = WorkbookRecordUi(
        source = StagedWorkbook(File(file.fileName), filename, file.sizeBytes, file.sha256),
        copyName = "Sample copy.xlsm", linked = file, progress = null, cloudReview = true, cover = null,
        sheets = listOf(RecordSheet(
            SheetRef("Books", "xl/worksheets/sheet1.xml"), 0, 126,
            listOf(CatalogueField("Title", 0), CatalogueField("Notes", 1)), false,
            includedCovers = setOf("D126"),
        )),
        drafts = mapOf(0 to mapOf(0 to "Night harbor", 1 to "Line one\nLine two\nLine three\nLine four")),
    )
    private val cancelled = AtomicInteger()
    private val submitted = AtomicInteger()
    @Volatile private var submittedAction: AfterSaveAction? = null

    private fun render(
        screen: ActivityScenario<MainActivity>, initial: WorkbookRecordUi,
        width: Int, height: Int, scale: Float, dark: Boolean,
    ) {
        screen.onActivity { activity ->
            activity.setContent {
                BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                    val density = minOf(constraints.maxWidth.toFloat() / width, constraints.maxHeight.toFloat() / height)
                    CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                        BookCoverTheme(darkTheme = dark) {
                            Surface(Modifier.size(width.dp, height.dp)) {
                                var current by remember(initial) { mutableStateOf(initial) }
                                WorkbookUpdateReview(current, { cancelled.incrementAndGet() },
                                    { current = current.copy(expansionAccepted = it) },
                                    { current = current.copy(afterSave = it) },
                                    { submittedAction = current.afterSave; submitted.incrementAndGet() })
                            }
                        }
                    }
                }
            }
        }
        inst.waitForIdleSync()
    }

    private fun tree(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        repeat(node.childCount) { node.getChild(it)?.let { child -> yieldAll(tree(child)) } }
    }

    private fun nodes() = inst.uiAutomation.rootInActiveWindow
        ?.takeIf { it.packageName == inst.targetContext.packageName }?.let { tree(it).toList() }.orEmpty()

    private fun find(text: String, scroll: Boolean = false): AccessibilityNodeInfo {
        repeat(45) { attempt ->
            val all = nodes()
            all.firstOrNull { it.text?.toString() == text && it.isVisibleToUser }?.let { return it }
            if (scroll && attempt % 6 == 5) {
                all.firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            }
            SystemClock.sleep(80)
        }
        throw AssertionError("Missing review text: $text")
    }

    private fun control(label: String) = generateSequence(find(label)) { it.parent }
        .first { it.isClickable || it.isCheckable || it.className == "android.widget.Button" }

    private fun expectEnabled(label: String, enabled: Boolean) {
        repeat(24) {
            if (control(label).isEnabled == enabled) return
            SystemClock.sleep(80)
        }
        assertEquals(label, enabled, control(label).isEnabled)
    }

    private fun click(label: String) {
        assertTrue(label, control(label).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        inst.waitForIdleSync()
    }

    private fun expectChoice(selected: String) {
        val labels = listOf(view, gallery, camera)
        var diagnostics = ""
        repeat(24) {
            // For merged rows Compose can expose the role on a virtual child and the
            // checked state on its parent. Require exactly one radio per labelled row.
            val rows = labels.associateWith { control(it) }
            val branches = rows.mapValues { (_, row) -> tree(row).toList() }
            if (rows.values.distinct().size == labels.size &&
                branches.values.all { branch -> branch.count { it.className?.toString() == "android.widget.RadioButton" } == 1 } &&
                rows.all { (label, row) ->
                    row.isEnabled && row.isCheckable && (row.isChecked || row.isSelected) == (label == selected)
                }
            ) return
            diagnostics = branches.entries.joinToString { (label, branch) ->
                "$label " + branch.joinToString(prefix = "[", postfix = "]") { node ->
                    "${node.className} checkable=${node.isCheckable} checked=${node.isChecked} " +
                        "selected=${node.isSelected} enabled=${node.isEnabled} clickable=${node.isClickable}"
                }
            }
            SystemClock.sleep(80)
        }
        fail("Expected only $selected to be selected in the radio group. $diagnostics")
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("reviewProof") != "true") return
        val dir = File(inst.targetContext.cacheDir, "review-proof").apply { mkdirs() }
        val bitmap = requireNotNull(inst.uiAutomation.takeScreenshot())
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun protectedRowsRequireSeparateApprovalAtLargeType() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            render(screen, draft, 320, 760, 1.5f, false)
            find(filename)
            find("Add row 127 · Books")
            find("D126 · Required to update Google Drive")
            val update = "Update Google Drive"
            expectEnabled(update, false)
            assertFalse(control(approval).isChecked)
            val upper = Rect().also { control(update).getBoundsInScreen(it) }
            val lower = Rect().also { control("Keep editing").getBoundsInScreen(it) }
            assertTrue("The two stacked actions need a gap", upper.bottom < lower.top)
            capture("narrow-large-text")
            find("D126 · Existing cover note · kept in place", scroll = true)
            find(camera, scroll = true)
            find(filename)
            find("Add row 127 · Books")
            click(gallery)
            find(access, scroll = true)
            assertFalse(control(approval).isChecked)
            expectEnabled(update, false)
            click(approval)
            expectEnabled(update, true)
            capture("narrow-approved")
            click(approval)
            expectEnabled(update, false)
            click("Keep editing")
            assertEquals(1, cancelled.get())
            assertEquals(0, submitted.get())
        }
    }

    @Test fun shortWindowCanReachEditChangesAndBothActions() {
        val edit = ExistingRecordDraft(mapOf(0 to "Harbor"), mapOf(0 to "Quiet harbor"))
        val revised = draft.copy(
            linked = file.copy(origin = WorkbookOrigin.ONEDRIVE), drafts = emptyMap(),
            editRow = 2, rowDrafts = mapOf((0 to 2) to edit),
        )
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            render(screen, revised, 640, 320, 1f, true)
            find("Edit row 3 · Books")
            find("Before  Harbor", scroll = true)
            find("After  Quiet harbor", scroll = true)
            find("Keep editing", scroll = true)
            find(filename)
            find("Edit row 3 · Books")
            assertFalse(nodes().any { it.text?.toString() == approval })
            assertFalse(nodes().any { it.text?.toString() in listOf("After update", view, gallery, camera, access) })
            assertTrue(control("Update OneDrive").isEnabled)
            capture("wide-short-edit")
            click("Keep editing")
            assertEquals(1, cancelled.get())
            assertEquals(0, submitted.get())
        }
    }

    @Test fun ordinaryAppendNeedsOnlyTheExplicitUpdate() {
        val ordinary = draft.copy(sheets = listOf(draft.sheets.single().copy(includedCovers = emptySet())))
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            render(screen, ordinary, 420, 800, 1f, false)
            find("Add row 127 · Books")
            assertFalse(nodes().any { it.text?.toString() == approval })
            assertEquals(0, submitted.get())
            find(camera, scroll = true)
            expectChoice(view)
            assertFalse(nodes().any { it.text?.toString() == access })
            val bounds = listOf(view, gallery, camera).map { label ->
                Rect().also { control(label).getBoundsInScreen(it) }
            }
            assertTrue("Radio targets must have gaps", bounds.zipWithNext().all { (a, b) -> a.bottom < b.top })
            capture("regular-append")
            click(camera)
            find(access, scroll = true)
            expectChoice(camera)
            click(view)
            expectChoice(view)
            assertFalse(nodes().any { it.text?.toString() == access })
            click(gallery)
            find(access, scroll = true)
            expectChoice(gallery)
            capture("regular-gallery")
            assertEquals(0, submitted.get())
            click("Update Google Drive")
            assertEquals(1, submitted.get())
            assertEquals(AfterSaveAction.PICK_IMAGE, submittedAction)
        }
    }

    @Test fun shortLocalReviewKeepsCameraChoiceWithoutCloudAccess() {
        val local = draft.copy(
            linked = file.copy(origin = WorkbookOrigin.LOCAL, remote = null,
                local = LocalOrigin("content://sample/book", "Sample", true)),
            sheets = listOf(draft.sheets.single().copy(includedCovers = emptySet())),
            afterSave = AfterSaveAction.PICK_IMAGE,
        )
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            render(screen, local, 640, 320, 1f, true)
            find(gallery, scroll = true)
            assertTrue(control(gallery).let { it.isChecked || it.isSelected })
            find(camera, scroll = true)
            click(camera)
            find("Keep editing", scroll = true)
            assertFalse(nodes().any { it.text?.toString() == access })
            capture("wide-short-local")
            click("Update original file")
            assertEquals(1, submitted.get())
            assertEquals(AfterSaveAction.SCAN_COVER, submittedAction)
        }
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.WorkbookRecordUi
import com.bookcovermatcher.core.excel.RecordSheet
import com.bookcovermatcher.core.excel.comments.CatalogueField
import com.bookcovermatcher.core.excel.comments.SheetRef
import com.bookcovermatcher.data.*
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import com.bookcovermatcher.ui.theme.BookCoverTheme
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/** Inert callbacks. No picker, authorization or actual workbook is used. */
class WorkbookCopyLabelsDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val remote = RemoteOrigin("private-item", path = "https://sample.invalid/private-path",
        accountKey = SelectedDriveFile.GRANT_KEY, syncedAt = 1_770_100_000_000L)
    private val first = SavedWorkbook("first", "Sample.xlsm", "Sample.xlsm", "xlsm", "one.xlsm",
        512L, "a".repeat(64), 0, null, false, origin = WorkbookOrigin.GOOGLE_DRIVE, remote = remote)
    private val second = first.copy(id = "second", fileName = "two.xlsm", sha256 = "b".repeat(64),
        remote = remote.copy(syncedAt = 1_770_200_000_000L))

    private fun tree(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        repeat(node.childCount) { node.getChild(it)?.let { child -> yieldAll(tree(child)) } }
    }

    private fun find(text: String): AccessibilityNodeInfo {
        repeat(36) { attempt ->
            val all = inst.uiAutomation.rootInActiveWindow?.takeIf { it.packageName == inst.targetContext.packageName }
                ?.let { tree(it).toList() }.orEmpty()
            assertFalse(all.any { it.text?.toString().orEmpty().contains("private-") || it.text?.toString().orEmpty().contains("picker:file") })
            all.firstOrNull { it.text?.toString() == text && it.isVisibleToUser }?.let { return it }
            if (attempt % 6 == 5) all.firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            SystemClock.sleep(80)
        }
        throw AssertionError("Missing copy label $text")
    }

    @Test fun twoRevisionsOfOnePickerFileChooseTheExactTappedCopy() {
        val choice = AtomicReference<SavedWorkbook>()
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.onActivity { activity ->
                activity.setContent {
                    BookCoverTheme(darkTheme = false) {
                        SavedWorkbookChoices(listOf(first, second), false, choice::set, {})
                    }
                }
            }
            for (entry in listOf(first, second)) {
                val row = generateSequence(find(savedCopySummary(entry))) { it.parent }.first { it.isClickable }
                assertTrue(row.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                inst.waitForIdleSync()
                assertEquals(entry, choice.getAndSet(null))
            }
        }
    }

    @Test fun sameNamedOneDriveCopiesCanBeChosenByFolderWithoutShowingTheFullPath() {
        fun copy(entry: SavedWorkbook, folder: String) = entry.copy(
            origin = WorkbookOrigin.ONEDRIVE,
            remote = remote.copy(
                itemId = "private-" + entry.id,
                path = "/drives/b!private-drive/root:/private-parent/$folder",
                accountKey = "microsoft:private-account",
            ),
        )
        val copies = listOf(copy(first, "Books"), copy(second, "TEST"))
        assertEquals(savedCopySummary(copies.first()), savedCopySummary(copies.last()))
        val choice = AtomicReference<SavedWorkbook>()
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.onActivity { activity ->
                activity.setContent {
                    BookCoverTheme(darkTheme = true) {
                        SavedWorkbookChoices(copies, false, choice::set, {})
                    }
                }
            }
            for ((index, folder) in listOf("Books", "TEST").withIndex()) {
                val row = generateSequence(find("Folder · $folder")) { it.parent }.first { it.isClickable }
                assertTrue(row.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                inst.waitForIdleSync()
                assertEquals(copies[index], choice.getAndSet(null))
            }
        }
    }

    @Test fun reviewRetainsTheAliasAndShowsTheSameCopyAtLargeType() {
        val linked = second.copy(displayName = "Winter catalogue", pinned = true)
        val draft = WorkbookRecordUi(
            StagedWorkbook(File(linked.fileName), linked.displayName, linked.sizeBytes, linked.sha256),
            "Sample copy.xlsm", linked = linked, progress = null, cloudReview = true, cover = null,
            sheets = listOf(RecordSheet(SheetRef("Books", "xl/worksheets/sheet1.xml"), 0, 128,
                listOf(CatalogueField("Title", 0)), false)),
            drafts = mapOf(0 to mapOf(0 to "Sample title")),
        )
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.onActivity { activity ->
                activity.setContent {
                    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                        val density = minOf(constraints.maxWidth / 320f, constraints.maxHeight / 760f)
                        CompositionLocalProvider(LocalDensity provides Density(density, 1.5f)) {
                            BookCoverTheme(darkTheme = true) {
                                Surface(Modifier.size(320.dp, 760.dp)) {
                                    WorkbookUpdateReview(draft, {}, {}, {}) { fail("No submission") }
                                }
                            }
                        }
                    }
                }
            }
            find(linked.originalName)
            find("Add row 129 · Books")
            find("Google Drive · Google Picker")
            find("Pinned")
            find(linked.displayName)
            find(savedCopySummary(linked))
            find("Keep editing")
        }
    }
}

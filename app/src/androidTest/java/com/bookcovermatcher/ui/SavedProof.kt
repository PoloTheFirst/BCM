// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.data.LocalOrigin
import com.bookcovermatcher.data.RemoteOrigin
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import com.bookcovermatcher.ui.theme.BookCoverTheme
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicReference

class SavedProof {
    private val base = SavedWorkbook("a", "BCM-TEST.xlsm", "BCM-TEST.xlsm", "xlsm", "a.xlsm",
        512L, "c".repeat(64), 0L, null, false, sheetCount = 2)
    private val drive = base.copy(id = "picker", pinned = true, origin = WorkbookOrigin.GOOGLE_DRIVE,
        remote = RemoteOrigin("picker-sample", accountKey = SelectedDriveFile.GRANT_KEY))
    private val files = base.copy(id = "files", local = LocalOrigin("content://sample/1", "sample", true))
    private val one = base.copy(id = "one", origin = WorkbookOrigin.ONEDRIVE, remote = RemoteOrigin("one-sample"),
        displayName = "December convention catalogue · 同人誌 · multiple authors and very long titles.xlsm")

    private fun tree(n: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(n)
        for (i in 0 until n.childCount) n.getChild(i)?.let { yieldAll(tree(it)) }
    }

    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val audit get() = InstrumentationRegistry.getArguments().getString("savedProof") == "true"
    private fun nodes() = inst.uiAutomation.rootInActiveWindow
        ?.takeIf { it.packageName == inst.targetContext.packageName }
        ?.let { tree(it).toList() }.orEmpty()

    private fun capture(name: String) {
        if (!audit) return
        val dir = File(inst.targetContext.cacheDir, "saved-proof").apply { mkdirs() }
        val bmp = requireNotNull(inst.uiAutomation.takeScreenshot())
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    private fun find(label: String, clickable: Boolean = false): AccessibilityNodeInfo {
        for (i in 0..24) {
            val nodes = nodes()
            val node = nodes.firstOrNull { it.text?.toString() == label }
            if (node != null) {
                if (!clickable) return node
                generateSequence(node) { it.parent }.firstOrNull { it.isClickable && it.isEnabled }?.let { return it }
            }
            if (i % 6 == 5) nodes.firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            SystemClock.sleep(100)
        }
        throw AssertionError("Could not find $label")
    }

    private fun click(label: String) {
        assertTrue(label, find(label, clickable = true).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        inst.waitForIdleSync()
    }

    @Test fun savedSourceLabelsNeverDependOnFilename() {
        assertEquals("Google Drive · Google Picker", savedSourceName(drive))
        assertEquals("Android Files", savedSourceName(files))
        assertEquals("OneDrive", savedSourceName(one))
        assertEquals("Local copy", savedSourceName(base))
        assertEquals("Google Drive · Re-link needed", savedSourceName(drive.copy(remote = RemoteOrigin("legacy"))))
    }

    @Test fun sameNameSelectionsReturnTheirOwnIds() {
        val fired = AtomicReference("")
        val entries = listOf(drive, files, one)
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            for (dark in if (audit) listOf(false,true) else listOf(false)) {
                val theme = if (dark) "dark" else "light"
                for (mode in if (audit) listOf("filled","empty","loading") else listOf("filled")) {
                    screen.onActivity { activity ->
                        activity.setContent {
                            key(theme,mode) {
                                BookCoverTheme(darkTheme = dark) {
                                    Surface {
                                        SavedWorkbookChoices(
                                            if (mode == "empty") emptyList() else entries, mode == "loading",
                                            { fired.set(it.id) }, { fired.set("close") },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    inst.waitForIdleSync()
                    SystemClock.sleep(480)
                    capture("$theme-$mode")
                    val labels = if (mode == "filled") listOf(
                        "Google Drive · Google Picker" to "picker",
                        "Pinned" to "picker",
                        "Android Files" to "files",
                        "OneDrive" to "one",
                        "Close" to "close",
                    ) else listOf("Close" to "close")
                    for ((label, id) in labels) {
                        fired.set("")
                        click(label)
                        assertEquals(label, id, fired.get())
                    }
                    if (audit && mode == "filled") {
                        nodes().firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                        SystemClock.sleep(450)
                        capture("$theme-list")
                    }
                }
            }
        }
    }

    @Test fun libraryRequiresExplicitRemovalOfTheDisplayedCopy() {
        val fired = AtomicReference("")
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            for (dark in if (audit) listOf(false, true) else listOf(false)) {
                val theme = if (dark) "dark" else "light"
                fired.set("")
                screen.onActivity { activity ->
                    activity.setContent {
                        key(theme) {
                            BookCoverTheme(darkTheme = dark) {
                                Surface {
                                    Column(
                                        Modifier.fillMaxSize().systemBarsPadding()
                                            .verticalScroll(rememberScrollState()).padding(WorkspaceSpacing.card),
                                    ) {
                                        SavedWorkbookCard(
                                            entry = drive, selectedForComparison = false,
                                            onOpen = { fired.set("open") }, onCompare = { fired.set("compare") },
                                            onRename = { fired.set("rename") }, onPin = { fired.set("pin") },
                                            onRemove = { fired.set("remove") },
                                            sourceDetails = {
                                                TextButton(onClick = { fired.set("details") }) { Text("Source details") }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                inst.waitForIdleSync()
                SystemClock.sleep(480)
                find("Pinned")
                capture("$theme-library")
                click("Unpin")
                assertEquals("pin", fired.getAndSet(""))
                click("Remove")
                find("Remove from the library?")
                find("Google Drive · Google Picker")
                find(drive.displayName)
                assertEquals("", fired.get())
                capture("$theme-removal")
                click("Cancel")
                find("Remove")
                assertEquals("", fired.get())
                click("Remove")
                click("Remove saved copy")
                assertEquals("remove", fired.get())
            }
        }
    }
}

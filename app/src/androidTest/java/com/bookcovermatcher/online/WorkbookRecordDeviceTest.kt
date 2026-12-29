// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.CommentsSection
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.core.excel.*
import com.bookcovermatcher.data.ImportResult
import com.bookcovermatcher.data.WorkbookLibrary
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** For a disposable test profile. Never select a real workbook or grant write access to a provider. */
@RunWith(AndroidJUnit4::class)
class WorkbookRecordDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun await(label: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 15_000
        do {
            if (condition()) return
            SystemClock.sleep(100)
        } while (SystemClock.uptimeMillis() < deadline)
        fail("Timed out waiting for $label")
    }

    private fun nodes(node: AccessibilityNodeInfo? = instrumentation.uiAutomation.rootInActiveWindow): Sequence<AccessibilityNodeInfo> =
        sequence {
            if (node != null) {
                yield(node)
                for (index in 0 until node.childCount) yieldAll(nodes(node.getChild(index)))
            }
        }

    private fun click(label: String) {
        await(label) {
            val text = nodes().firstOrNull { it.text?.toString() == label }
            val target = generateSequence(text) { it.parent }.firstOrNull { it.isClickable && it.isEnabled }
            target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
    }

    @Test fun supplementaryCharactersRemainValidXmlAfterAddAndEdit() {
        val dir = kotlin.io.path.createTempDirectory(context.cacheDir.toPath(), "record-xml-").toFile()
        try {
            val original = File(dir, "book.xlsm").apply { writeBytes(syntheticWorkbook()) }
            val added = File(dir, "added.xlsm")
            val edited = File(dir, "edited.xlsm")
            fun sha(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes())
                .joinToString("") { "%02x".format(it) }
            val title = "Sea \uD83C\uDF0A \uD840\uDC00"
            WorkbookRecordWriter.append(original, sha(original), added, WorkbookRecordWriter.inspect(original).single(),
                mapOf(0 to title), null)
            WorkbookRecordWriter.update(added, sha(added), edited, WorkbookRecordWriter.inspect(added).single(),
                1, mapOf(1 to "New author"))
            for (file in listOf(added, edited)) {
                ZipFile(file).use { zip ->
                    val xml = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).bufferedReader().readText()
                    assertEquals(xml, validXmlReferences(xml))
                }
                assertEquals(title, WorkbookRecordWriter.inspect(file).single().existingValues(1)[0])
            }
        } finally { dir.deleteRecursively() }
    }

    @Test fun closedPreviewCannotBorrowSummaryOrNameFromAnIdenticalCopy() {
        val library = WorkbookLibrary(File(context.filesDir, "workbooks"))
        val bytes = syntheticWorkbook()
        fun copy(name: String) = (library.saveRecordCopy(bytes.inputStream(), name) as ImportResult.Added).workbook
        val first = copy("Preview first.xlsx")
        val second = copy("Preview second.xlsx")
        try {
            ActivityScenario.launch(MainActivity::class.java).use { screen ->
                lateinit var vm: MainViewModel
                screen.onActivity {
                    vm = ViewModelProvider(it)[MainViewModel::class.java]
                    vm.openSavedWorkbook(first.id)
                    vm.closeWorkbookComments()
                    vm.openSavedWorkbook(second.id)
                }
                await("summary for second copy") { library.byId(second.id)?.sheetCount != null }
                assertNull(library.byId(first.id)?.sheetCount)
                screen.onActivity { vm.openSavedWorkbook(first.id) }
                await("preview of first copy") { !vm.comments.ui.value.loading }
                assertEquals(first.displayName, vm.comments.ui.value.workbookName)
                await("summary for first copy") { library.byId(first.id)?.sheetCount != null }
                screen.onActivity { vm.closeWorkbookComments() }
            }
        } finally {
            library.remove(first.id)
            library.remove(second.id)
        }
    }

    @Test fun addFromViewerValidateRotateAndReopenSavedCopy() {
        val directory = File(context.filesDir, "workbooks")
        val library = WorkbookLibrary(directory)
        val bytes = syntheticWorkbook()
        val imported = library.import(bytes.inputStream(), "Workbook form.xlsx")
        val entry = when (imported) {
            is ImportResult.Added -> imported.workbook
            is ImportResult.AlreadySaved -> imported.workbook
            is ImportResult.Rejected -> error(imported.message)
        }
        val initialIds = library.list().map { it.id }
        var savedId: String? = null
        val label = "Atelier volume 42"
        try {
            ActivityScenario.launch(MainActivity::class.java).use { screen ->
                lateinit var vm: MainViewModel
                screen.onActivity {
                    vm = ViewModelProvider(it)[MainViewModel::class.java]
                    vm.openSavedWorkbook(entry.id)
                }
                await("sheet") { vm.ui.value.comments.open && !vm.ui.value.comments.loading }
                click("Add record")
                click("Save a copy and open")
                await("empty-title error") { vm.records.ui.value?.error?.contains("title") == true }
                assertEquals(initialIds, library.list().map { it.id })
                await("title editor") {
                    val field = nodes().firstOrNull { it.isEditable } ?: return@await false
                    field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, label)
                    })
                }
                await("typed title") { vm.records.ui.value?.values?.get(0) == label }
                screen.recreate()
                await("retained draft") {
                    nodes().any { it.isEditable && it.text?.toString()?.contains(label) == true } &&
                        nodes().any { it.text?.toString() == "Save a copy and open" }
                }
                // Accessibility can see recreated fields before the dialog reaches the compositor.
                instrumentation.waitForIdleSync()
                SystemClock.sleep(500)
                instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
                    File(context.getExternalFilesDir(null), "record-form.png").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                click("Save a copy and open")
                await("saved copy") {
                    val current = vm.ui.value
                    current.openWorkbookId != null && current.openWorkbookId != entry.id &&
                        current.comments.section == CommentsSection.CATALOGUE && !current.comments.loading
                }
                savedId = requireNotNull(vm.ui.value.openWorkbookId)
                assertEquals(label, vm.ui.value.comments.tables.single().records.single().values.first())
                assertArrayEquals(bytes, library.fileOf(entry).readBytes())
                await("export action") { nodes().any { it.text?.toString() == "Export copy" } }
            }
            val saved = requireNotNull(WorkbookLibrary(directory).byId(requireNotNull(savedId)))
            assertNotEquals(entry.sha256, saved.sha256)
            assertNull(saved.local)
            assertNull(saved.remote)
            ActivityScenario.launch(MainActivity::class.java).use { screen ->
                lateinit var vm: MainViewModel
                screen.onActivity {
                    vm = ViewModelProvider(it)[MainViewModel::class.java]
                    vm.openSavedWorkbook(saved.id)
                }
                await("reopened row") {
                    vm.ui.value.comments.tables.firstOrNull()?.records?.firstOrNull()?.values?.firstOrNull() == label
                }
            }
        } finally {
            savedId?.takeIf { it !in initialIds }?.let { library.remove(it) }
            if (imported is ImportResult.Added) library.remove(entry.id)
        }
    }

    @Test fun androidXmlRoundTripsCoverIntoMatcher() {
        val file = File.createTempFile("book-", ".xlsx", context.cacheDir)
        val copy = File.createTempFile("copy-", ".xlsx", context.cacheDir)
        try {
            val bytes = syntheticWorkbook()
            file.writeBytes(bytes)
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val target = WorkbookRecordWriter.inspect(file).single()
            val jpeg = instrumentation.context.assets.open("cover.jpg").use { it.readBytes() }
            WorkbookRecordWriter.append(file, sha, copy, target, mapOf(0 to "Book & sample"), jpeg)
            JavaZipSource(ZipFile(copy)).use { zip ->
                val covers = WorkbookImageExtractor.extractAll(zip, CellRange.parse("A1:Z99")) { it.bytes }
                assertArrayEquals(jpeg, covers.single().payload)
                assertEquals("A2", covers.single().cell)
            }
        } finally {
            file.delete()
            copy.delete()
        }
    }
}

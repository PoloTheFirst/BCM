// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.CommentsSection
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.data.ImportResult
import com.bookcovermatcher.data.WorkbookLibrary
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class EditRowDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val directory = File(instrumentation.targetContext.filesDir, "workbooks")

    /** Two existing records, so writing to the wrong row or appending a duplicate fails the test. */
    private fun workbook(): ByteArray = ByteArrayOutputStream().also { output ->
        val office = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val pkg = "http://schemas.openxmlformats.org/package/2006"
        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val mime = "application/vnd.openxmlformats-officedocument.spreadsheetml"
        fun row(n: Int, a: String, b: String) = """<row r="$n">
            <c r="A$n" t="inlineStr"><is><t>$a</t></is></c>
            <c r="B$n" t="inlineStr"><is><t>$b</t></is></c></row>"""
        ZipOutputStream(output).use { zip ->
            zip.setComment(UUID.randomUUID().toString())
            fun part(path: String, xml: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(xml.toByteArray())
                zip.closeEntry()
            }
            part("[Content_Types].xml", """<Types xmlns="$pkg/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/xl/workbook.xml" ContentType="$mime.sheet.main+xml"/>
                <Override PartName="/xl/worksheets/sheet1.xml" ContentType="$mime.worksheet+xml"/></Types>""")
            part("_rels/.rels", """<Relationships xmlns="$pkg/relationships">
                <Relationship Id="rId1" Type="$office/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            part("xl/workbook.xml", """<workbook xmlns="$main" xmlns:r="$office">
                <sheets><sheet name="Books" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            part("xl/_rels/workbook.xml.rels", """<Relationships xmlns="$pkg/relationships">
                <Relationship Id="rId1" Type="$office/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""")
            part("xl/worksheets/sheet1.xml", """<worksheet xmlns="$main"><sheetData>
                ${row(1, "Title", "Author")}${row(2, "Night harbor", "Rin")}${row(3, "Morning", "Kai")}
                </sheetData></worksheet>""")
        }
    }.toByteArray()

    private fun await(label: String, ready: () -> Boolean) {
        val limit = SystemClock.uptimeMillis() + 15_000
        while (!ready()) {
            check(SystemClock.uptimeMillis() < limit) { "Waiting for $label" }
            SystemClock.sleep(80)
        }
    }

    private fun nodes(
        node: AccessibilityNodeInfo? = instrumentation.uiAutomation.rootInActiveWindow,
    ): Sequence<AccessibilityNodeInfo> = sequence {
        if (node != null) {
            yield(node)
            repeat(node.childCount) { yieldAll(nodes(node.getChild(it))) }
        }
    }

    private fun click(label: String) = await(label) {
        val node = nodes().firstOrNull { it.text?.toString() == label }
        generateSequence(node) { it.parent }.firstOrNull { it.isEnabled && it.isClickable }
            ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    private fun assertRows(vm: MainViewModel, title: String) {
        val table = vm.ui.value.comments.tables.single()
        assertEquals(2, table.records.size)
        assertEquals(listOf(title, "Rin"), table.recordAt(1)?.values)
        assertEquals(listOf("Morning", "Kai"), table.recordAt(2)?.values)
    }

    private fun capture(name: String) {
        instrumentation.waitForIdleSync()
        SystemClock.sleep(450)
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(instrumentation.targetContext.getExternalFilesDir(null), name).outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
    }

    @Test fun editFromViewerReviewAndReopenRevisedCopy() = edit(fromForm = false)
    @Test fun chooseExistingRowFromForm() = edit(fromForm = true)

    @Test fun reviewLinkedWorkbookAndCancelWithoutAuthorizing() {
        val library = WorkbookLibrary(directory)
        val original = workbook()
        val entry = (library.saveRecordCopy(original.inputStream(), "Doujin catalogue.xlsx") as ImportResult.Added).workbook
        try {
            for (google in listOf(true, false)) {
                val provider = if (google) "Google Drive" else "OneDrive"
                val origin = if (google) com.bookcovermatcher.data.WorkbookOrigin.GOOGLE_DRIVE
                    else com.bookcovermatcher.data.WorkbookOrigin.ONEDRIVE
                val link = com.bookcovermatcher.data.RemoteOrigin("fixture",
                    accountKey = if (google) "picker:file" else "microsoft:fixture")
                checkNotNull(library.setRemote(entry.id, link, origin))
                ActivityScenario.launch(MainActivity::class.java).use { screen ->
                    lateinit var vm: MainViewModel
                    screen.onActivity {
                        vm = ViewModelProvider(it)[MainViewModel::class.java]
                        vm.openSavedWorkbook(entry.id)
                    }
                    await("cloud catalogue") { vm.ui.value.comments.tables.isNotEmpty() && !vm.ui.value.comments.loading }
                    screen.onActivity { vm.openRecordEditor(title = "A quiet afternoon") }
                    await("suggested title") { vm.records.ui.value?.values?.get(0) == "A quiet afternoon" }
                    if (google) capture("suggested-record.png")
                    screen.onActivity { vm.records.change(1, "Rin") }
                    click("Review $provider update")
                    await("confirm cloud destination") { nodes().any { it.text?.toString() == "Update $provider" } }
                    capture(if (google) "google-review.png" else "onedrive-review.png")
                    click("Keep editing")
                    await("preserve form") { vm.records.ui.value?.cloudReview == false }
                    assertEquals("Rin", vm.records.ui.value?.values?.get(1))
                    assertArrayEquals(original, library.fileOf(entry).readBytes())
                }
            }
        } finally { library.remove(entry.id) }
    }

    private fun edit(fromForm: Boolean) {
        val library = WorkbookLibrary(directory)
        val original = workbook()
        val entry = (library.import(original.inputStream(), "Row editor.xlsx") as ImportResult.Added).workbook
        val before = library.list().map { it.id }.toSet()
        val revised = "Night harbor & stars"
        var copy: String? = null
        try {
            ActivityScenario.launch(MainActivity::class.java).use { screen ->
                lateinit var vm: MainViewModel
                screen.onActivity {
                    vm = ViewModelProvider(it)[MainViewModel::class.java]
                    vm.openSavedWorkbook(entry.id)
                }
                await("catalogue") { vm.ui.value.comments.tables.isNotEmpty() && !vm.ui.value.comments.loading }
                assertRows(vm, "Night harbor")
                if (fromForm) {
                    screen.onActivity { vm.openRecordEditor() }
                    click("Edit existing")
                    await("row picker") { nodes().any { it.text?.toString() == "Row 2 · Night harbor" } }
                    capture("choose-record.png")
                    click("Row 2 · Night harbor")
                } else screen.onActivity { vm.openRecordEditor(editRow = 1, editSheet = "Books") }
                await("prefilled title") { vm.records.ui.value?.values?.get(0) == "Night harbor" }
                assertEquals("Rin", vm.records.ui.value?.values?.get(1))
                if (!fromForm) {
                    await("visible edit form") { nodes().any { it.isEditable } }
                    capture("edit-record.png")
                }
                await("edit title field") {
                    val title = nodes().firstOrNull { it.isEditable && it.text?.contains("Night harbor") == true }
                    title?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, revised)
                    }) == true
                }
                await("revised draft") { vm.records.ui.value?.values?.get(0) == revised }
                click("Review changes")
                await("review before writing") { nodes().any { it.text?.toString() == "Save revised copy" } }
                assertEquals(before, library.list().map { it.id }.toSet())
                if (!fromForm) capture("review-record.png")
                click("Save revised copy")
                await("new copy active") {
                    val state = vm.ui.value
                    state.openWorkbookId?.let { it !in before } == true &&
                        state.comments.section == CommentsSection.CATALOGUE && !state.comments.loading &&
                        state.comments.tables.singleOrNull()?.recordAt(1)?.values?.firstOrNull() == revised
                }
                copy = requireNotNull(vm.ui.value.openWorkbookId)
                assertRows(vm, revised)
                assertArrayEquals(original, library.fileOf(entry).readBytes())
            }
            val saved = requireNotNull(WorkbookLibrary(directory).byId(requireNotNull(copy)))
            assertNotEquals(entry.sha256, saved.sha256)
            assertNull(saved.local)
            assertNull(saved.remote)
            ActivityScenario.launch(MainActivity::class.java).use { screen ->
                lateinit var vm: MainViewModel
                screen.onActivity {
                    vm = ViewModelProvider(it)[MainViewModel::class.java]
                    vm.openSavedWorkbook(saved.id)
                }
                await("reopened copy") { vm.ui.value.comments.tables.isNotEmpty() && !vm.ui.value.comments.loading }
                assertRows(vm, revised)
            }
        } finally {
            copy?.takeIf { it !in before }?.let { library.remove(it) }
            library.remove(entry.id)
        }
    }
}

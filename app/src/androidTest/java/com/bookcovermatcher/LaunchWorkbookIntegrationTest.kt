// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.camera.CoverReview
import com.bookcovermatcher.core.excel.comments.SheetCells
import com.bookcovermatcher.core.remote.RemoteDiagnostics
import com.bookcovermatcher.core.vision.PixelImage
import com.bookcovermatcher.data.*
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Opt in on an emulator with -e launchTest true. No activity, picker or remote job is started. */
class LaunchWorkbookIntegrationTest {
    internal class TestApplication(context: Context, private val root: File) : Application() {
        private val stores = mutableMapOf<String, SharedPreferences>()

        init { attachBaseContext(context) }

        override fun getApplicationContext(): Context = this
        override fun getFilesDir() = File(root, "files").apply { mkdirs() }
        override fun getCacheDir() = File(root, "cache").apply { mkdirs() }
        override fun getSystemService(name: String): Any? =
            if (name == Context.CONNECTIVITY_SERVICE) null else super.getSystemService(name)

        // Use real Android preferences under a per-run namespace, including through applicationContext.
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val isolated = "${root.name}-$name"
            return stores.getOrPut(isolated) { super.getSharedPreferences(isolated, MODE_PRIVATE) }
        }

        fun dispose() {
            for ((name, prefs) in stores) {
                prefs.edit().commit() // Wait for queued apply() writes before deleting this test store.
                super.deleteSharedPreferences(name)
            }
        }
    }

    /** Clear the store and await the VM's coroutines before reusing or deleting the fixture. */
    internal suspend fun withViewModel(app: Application, block: suspend MainViewModel.() -> Unit) {
        withContext(Dispatchers.Main.immediate) {
            val store = ViewModelStore()
            val factory = object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    requireNotNull(modelClass.cast(MainViewModel(app, false)))
            }
            var job: Job? = null
            try {
                val vm = ViewModelProvider(store, factory)[MainViewModel::class.java]
                job = vm.viewModelScope.coroutineContext.job
                withTimeout(20_000) { vm.block() }
            } finally {
                store.clear()
                job?.join()
            }
        }
    }

    internal fun workbook(value: Int, secondSheet: Boolean = false): ByteArray {
        val output = ByteArrayOutputStream()
        val ns = "http://schemas.openxmlformats.org"
        val main = "$ns/spreadsheetml/2006/main"
        val rel = "$ns/officeDocument/2006/relationships"
        ZipOutputStream(output).use { zip ->
            zip.setLevel(0) // Same-size, valid replacement workbook for the stale-content test.
            fun part(name: String, body: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
            val extraType = if (secondSheet) """<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" else ""
            val extraSheet = if (secondSheet) """<sheet name="Summer" sheetId="2" r:id="rId2"/>""" else ""
            val extraRel = if (secondSheet) """<Relationship Id="rId2" Type="$rel/worksheet" Target="worksheets/sheet2.xml"/>""" else ""
            part("[Content_Types].xml", """<Types xmlns="$ns/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/xl/workbook.xml" ContentType="application/vnd.ms-excel.sheet.macroEnabled.main+xml"/>
                <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                $extraType</Types>""")
            part("_rels/.rels", """<Relationships xmlns="$ns/package/2006/relationships">
                <Relationship Id="rId1" Type="$rel/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            part("xl/workbook.xml", """<workbook xmlns="$main" xmlns:r="$rel"><sheets>
                <sheet name="Books" sheetId="1" r:id="rId1"/>$extraSheet</sheets></workbook>""")
            part("xl/_rels/workbook.xml.rels", """<Relationships xmlns="$ns/package/2006/relationships">
                <Relationship Id="rId1" Type="$rel/worksheet" Target="worksheets/sheet1.xml"/>$extraRel</Relationships>""")
            fun cell(address: String, text: String) = """<c r="$address" t="inlineStr"><is><t>$text</t></is></c>"""
            val data = buildString {
                append("""<row r="1">""")
                // D is intentionally absent. Suggestions and the manual edit must keep their Excel coordinates.
                for ((column, label) in mapOf(
                    "A" to "Title", "B" to "Artist", "C" to "Circle", "E" to "Source", "F" to "Notes",
                    "G" to "Cover", "H" to "DLsite ID", "I" to "Price", "J" to "Publisher",
                )) append(cell("${column}1", label))
                append("</row>")
                for (number in 2..128) {
                    append("""<row r="$number">""")
                    append(cell("A$number", "Existing volume $number"))
                    append(cell("B$number", "Artist $value"))
                    append("</row>")
                }
            }
            val worksheet = """<worksheet xmlns="$main" xmlns:r="$rel">
                <dimension ref="A1:J128"/><sheetData>$data</sheetData></worksheet>"""
            part("xl/worksheets/sheet1.xml", worksheet)
            if (secondSheet) part("xl/worksheets/sheet2.xml", worksheet)
        }
        return output.toByteArray()
    }

    private suspend fun MainViewModel.chooseAndRemember(entry: SavedWorkbook) {
        chooseSavedCopy(entry)
        val visible = requireNotNull(ui.first { !it.workbookLoading && it.workbook != null }.workbook)
        assertEquals(entry.launchKey(), visible.savedKey)
        assertTrue(recordDestination(visible).contains("Google Picker"))
        setLaunchWorkbook(visible, true)
        assertEquals(entry.launchKey(), ui.value.launchWorkbookKey)
    }

    /** Check the actual review path, stopping before any authorization or submission. */
    private suspend fun MainViewModel.reviewWithoutSaving(
        library: WorkbookLibrary,
        picked: SavedWorkbook,
        pin: SavedWorkbook,
        original: ByteArray,
        replacement: ByteArray,
    ) {
        val selectedFile = library.fileOf(picked)
        val directory = requireNotNull(selectedFile.parentFile)
        val names = requireNotNull(directory.list()).toSet()
        val index = File(directory, "library.json").readBytes()
        fun assertUnchanged(expected: ByteArray) {
            assertEquals(names, requireNotNull(directory.list()).toSet())
            assertEquals(setOf(pin.id, picked.id), library.list().map { it.id }.toSet())
            assertArrayEquals(index, File(directory, "library.json").readBytes())
            assertArrayEquals(original, library.fileOf(pin).readBytes())
            assertArrayEquals(expected, selectedFile.readBytes())
        }
        suspend fun ready() = requireNotNull(records.ui.first { it != null && !it.busy })

        val url = "https://catalogue.invalid/work/RJ123456"
        val suggestions = mapOf(
            0 to "夜の港", 1 to "Rin", 2 to "Harbor Press", 4 to url,
            7 to "RJ123456", 8 to "600", 9 to "Sample Books",
        )
        openRecordEditor(
            title = "夜の港", author = "Rin", circle = "Harbor Press", url = url,
            identifier = "RJ123456", price = "600", publisher = "Sample Books",
        )
        val draft = ready()
        assertNull(draft.error)
        assertEquals(suggestions, draft.values)
        assertEquals(picked.id, draft.source.entryId)
        assertEquals(selectedFile, draft.source.file)
        assertEquals(picked.sha256, draft.source.sha256)
        val jpeg = requireNotNull(draft.cover).copyOf()
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)
        assertEquals("image/jpeg", options.outMimeType)
        assertEquals(64, options.outWidth)
        assertEquals(96, options.outHeight)

        val note = "Convention copy"
        val revised = suggestions + (5 to note)
        records.change(5, note)
        records.reviewCloud()
        val review = ready()
        assertNull(review.error)
        assertTrue(review.cloudReview)
        assertNull(review.editRow)
        assertEquals("Google Drive", review.provider)
        assertEquals(picked.id, review.linked?.id)
        assertEquals(picked.remote, review.linked?.remote)
        assertEquals(revised, review.values)
        assertArrayEquals(jpeg, review.cover)
        val sheet = requireNotNull(review.sheet)
        assertEquals("Books", sheet.sheet.name)
        assertEquals(127, sheet.records.size)
        assertEquals("Existing volume 128", sheet.records.last().values.first())
        assertEquals(129, sheet.row + 1)
        assertEquals("G129", SheetCells.cellRef(sheet.row, sheet.coverColumn))
        assertEquals("F129", SheetCells.cellRef(sheet.row, sheet.fields.single { it.label == "Notes" }.column))
        assertUnchanged(original)

        records.keepEditing()
        val retained = ready()
        assertFalse(retained.cloudReview)
        assertEquals(revised, retained.values)
        assertArrayEquals(jpeg, retained.cover)
        assertUnchanged(original)

        // Simulate another process replacing this fixture with an equally sized, valid workbook.
        // The stale review must leave both the new bytes and the unsaved draft exactly as they are.
        selectedFile.writeBytes(replacement)
        try {
            records.reviewCloud()
            val stale = ready()
            assertFalse(stale.cloudReview)
            assertTrue(stale.error?.contains("workbook changed", ignoreCase = true) == true)
            assertEquals(revised, stale.values)
            assertEquals(picked.id, stale.linked?.id)
            assertArrayEquals(jpeg, stale.cover)
            assertUnchanged(replacement)
        } finally {
            selectedFile.writeBytes(original)
        }
        records.close()
        assertNull(records.ui.value)
        assertUnchanged(original)
    }

    @Test fun nextCoverOpensTheVerifiedSecondSheetOrStopsWithoutChangingEitherSheet() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("launchTest") == "true")
        assumeTrue(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish" || Build.MODEL.startsWith("sdk_gphone"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "bcm-next-sheet-").toFile()
        val app = TestApplication(context, root)
        val oldSink = RemoteDiagnostics.sink
        try {
            val books = WorkbookLibrary(File(app.filesDir, "workbooks"))
            val bytes = workbook(1, secondSheet = true)
            val chosen = (books.importLinked(
                bytes.inputStream(), "Sample.xlsm", 2L, WorkbookOrigin.GOOGLE_DRIVE,
                RemoteOrigin("synthetic-picker", accountKey = SelectedDriveFile.GRANT_KEY),
            ) as ImportResult.Added).workbook
            val source = StagedWorkbook(books.fileOf(chosen), chosen.displayName, chosen.sizeBytes, chosen.sha256, chosen.id)
            runBlocking {
                withViewModel(app) {
                    suspend fun openNext(next: NextRecordSheet): WorkbookRecordUi {
                        records.open(source, "xlsm", null, null, "Night harbor", null, null, null, nextSheet = next)
                        return requireNotNull(records.ui.first { it != null && !it.busy })
                    }
                    val target = NextRecordSheet(chosen, "Summer")
                    val draft = openNext(target)
                    assertNull(draft.error)
                    assertEquals(listOf("Books", "Summer"), draft.sheets.map { it.sheet.name })
                    assertEquals("Summer", draft.sheet?.sheet?.name)
                    records.reviewCloud()
                    val review = requireNotNull(records.ui.first { it != null && !it.busy })
                    assertTrue(review.error, review.cloudReview)
                    assertEquals("Summer", review.sheet?.sheet?.name)
                    records.keepEditing()
                    records.close()
                    for (stale in listOf(NextRecordSheet(chosen, "Missing"), NextRecordSheet(chosen.copy(id = "other"), "Summer"))) {
                        val failed = openNext(stale)
                        assertNull(failed.sheet)
                        assertNotNull(failed.error)
                        records.close()
                    }
                    assertArrayEquals(bytes, source.file.readBytes())
                    val replacement = workbook(2, secondSheet = true)
                    assertEquals(bytes.size, replacement.size)
                    source.file.writeBytes(replacement)
                    val changed = openNext(target)
                    assertNull(changed.sheet)
                    assertNotNull(changed.error)
                    assertArrayEquals(replacement, source.file.readBytes())
                    records.close()
                }
            }
        } finally {
            RemoteDiagnostics.sink = oldSink
            try { app.dispose() } finally { root.deleteRecursively() }
        }
    }

    @Test fun remembersOnlyTheChosenImportAndRejectsStaleBytes() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("launchTest") == "true")
        assumeTrue(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish" || Build.MODEL.startsWith("sdk_gphone"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = Files.createTempDirectory(context.cacheDir.toPath(), "bcm-launch-test-").toFile()
        val app = TestApplication(context, root)
        val oldSink = RemoteDiagnostics.sink
        try {
            val library = WorkbookLibrary(File(app.filesDir, "workbooks"))
            val name = "Sample 同人誌.xlsm"
            val bytes = workbook(1)
            val replacement = workbook(2)
            assertEquals(bytes.size, replacement.size)
            val local = (library.import(bytes.inputStream(), name) as ImportResult.Added).workbook
            val pin = requireNotNull(library.setPinned(local.id, true))
            // Even the bytes and display names match. Only the import and its source distinguish them.
            val picked = (library.importLinked(
                bytes.inputStream(), name, 2L, WorkbookOrigin.GOOGLE_DRIVE,
                RemoteOrigin("synthetic-picker", accountKey = SelectedDriveFile.GRANT_KEY),
            ) as ImportResult.Added).workbook
            val key = picked.launchKey()
            assertNotEquals(pin.launchKey(), key)

            runBlocking {
                withViewModel(app) {
                    openLaunchWorkbook()
                    val initial = ui.first { it.savedWorkbooks.size == 2 }
                    assertNull(initial.launchWorkbookKey)
                    assertEquals(pin.id, initial.savedWorkbooks.shortcut(null)?.id)
                    assertNull(initial.workbook)
                    assertFalse(initial.workbookLoading)
                    chooseAndRemember(picked)
                }

                withViewModel(app) {
                    assertEquals(key, ui.value.launchWorkbookKey)
                    openLaunchWorkbook()
                    val visible = requireNotNull(ui.first { it.workbook != null && !it.workbookLoading }.workbook)
                    assertEquals(key, visible.savedKey)
                    assertTrue(recordDestination(visible).contains("Google Picker"))

                    openRecordEditor(title = "Stay on the requested sheet", editSheet = "Missing")
                    val unavailable = requireNotNull(records.ui.first { it != null && !it.busy })
                    assertNull(unavailable.sheet)
                    assertTrue(unavailable.error.orEmpty().contains("selected worksheet"))
                    assertFalse(unavailable.cloudReview)
                    records.close()

                    val image = PixelImage(IntArray(64 * 96) { 0xff556677.toInt() }, 64, 96)
                    cropReview.value = CoverReview(image, "sample.jpg", null)
                    finishCrop(image)
                    assertEquals("sample.jpg", ui.first { it.target != null && !it.isBusy }.imageName)
                    reviewWithoutSaving(library, picked, pin, bytes, replacement)
                    clearCover()
                    assertNull(ui.value.target)
                    assertNull(ui.value.imageName)
                    assertSame(visible, ui.value.workbook)
                    assertEquals(key, ui.value.launchWorkbookKey)
                    setLaunchWorkbook(visible, false)
                    assertNull(ui.value.launchWorkbookKey)
                }

                withViewModel(app) {
                    openLaunchWorkbook()
                    val state = ui.first { it.savedWorkbooks.size == 2 }
                    assertNull(state.launchWorkbookKey)
                    assertNull(state.workbook)
                    assertFalse(state.workbookLoading)
                    chooseAndRemember(picked)
                }

                library.fileOf(picked).writeBytes(replacement)
                withViewModel(app) {
                    assertEquals(key, ui.value.launchWorkbookKey)
                    openLaunchWorkbook()
                    val failed = ui.first { it.launchWorkbookKey == null && !it.workbookLoading }
                    assertNull(failed.workbook)
                    assertNull(Prefs(app).launchWorkbookKey)
                }

                library.fileOf(picked).writeBytes(bytes)
                withViewModel(app) {
                    ui.first { it.savedWorkbooks.size == 2 }
                    chooseAndRemember(picked)
                    removeSavedWorkbook(picked.id)
                    val remaining = ui.first { it.savedWorkbooks.size == 1 }
                    assertEquals(pin.id, remaining.savedWorkbooks.single().id)
                    assertNull(remaining.workbook)
                    assertNull(remaining.launchWorkbookKey)
                    assertNull(Prefs(app).launchWorkbookKey)
                }
            }
            assertArrayEquals(bytes, library.fileOf(pin).readBytes())
        } finally {
            RemoteDiagnostics.sink = oldSink
            try { app.dispose() } finally { root.deleteRecursively() }
        }
    }
}

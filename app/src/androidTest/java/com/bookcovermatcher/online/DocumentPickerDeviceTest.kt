// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.content.ContentValues
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.data.LocalWorkbookSource
import com.bookcovermatcher.data.WorkbookLibrary
import com.bookcovermatcher.data.WorkbookOrigin
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

/** Local provider only. Pending downloads are private to this app and carry no persistent grant. */
@SdkSuppress(minSdkVersion = 29)
class DocumentPickerDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val library = WorkbookLibrary(File(context.filesDir, "workbooks"))

    private fun await(label: String, ready: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (!ready()) {
            check(SystemClock.uptimeMillis() < deadline) { "Waiting for $label" }
            SystemClock.sleep(80)
        }
    }

    private fun withDocument(bytes: ByteArray, checkDocument: (Uri) -> Unit) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "picker-${UUID.randomUUID()}.xlsx")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
            checkDocument(uri)
            assertArrayEquals(bytes, requireNotNull(resolver.openInputStream(uri)).use { it.readBytes() })
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    // Give the shared navigation fixture a unique digest so unrelated saved copies cannot match it.
    private fun fixture(): ByteArray = ByteArrayOutputStream().also { output ->
        ZipOutputStream(output).use { zip ->
            zip.setComment(UUID.randomUUID().toString())
            ZipInputStream(syntheticWorkbook().inputStream()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    zip.putNextEntry(ZipEntry(entry.name))
                    input.copyTo(zip)
                    zip.closeEntry()
                }
            }
        }
    }.toByteArray()

    @Test fun pickedDocumentActivatesAnIndependentLinkedCopyWithoutPersistentPermission() {
        val bytes = fixture()
        val prior = library.list().map { it.id }.toSet()
        withDocument(bytes) { uri ->
            try {
                ActivityScenario.launch(MainActivity::class.java).use { screen ->
                    lateinit var vm: MainViewModel
                    screen.onActivity {
                        vm = ViewModelProvider(it)[MainViewModel::class.java]
                        vm.importWorkbook(uri, validateDocument = true, activate = true)
                    }
                    await("document activation") {
                        val state = vm.ui.value
                        !state.libraryBusy && !state.workbookLoading && state.workbook != null
                    }
                    val entry = library.list().single { it.id !in prior }
                    assertEquals(entry.displayName, vm.ui.value.workbook?.name)
                    assertEquals(WorkbookOrigin.LOCAL, entry.origin)
                    assertNull(entry.remote)
                    val source = requireNotNull(entry.local)
                    assertEquals(uri.toString(), source.uri)
                    assertFalse(source.retained)
                    assertTrue(kotlinx.coroutines.runBlocking { LocalWorkbookSource(context).check(source) }.text.contains("re-link"))
                    assertArrayEquals(bytes, library.fileOf(entry).readBytes())

                    withDocument(bytes) { duplicate ->
                        screen.onActivity { vm.importWorkbook(duplicate, validateDocument = true, activate = true) }
                        await("duplicate activation") { !vm.ui.value.libraryBusy && !vm.ui.value.workbookLoading }
                        assertEquals(source, library.byId(entry.id)?.local)
                        assertEquals(prior + entry.id, library.list().map { it.id }.toSet())
                    }
                    // A disguised ZIP must not replace the working copy or leave a new library row.
                    withDocument(byteArrayOf(80, 75, 3, 4)) { invalid ->
                        screen.onActivity { vm.importWorkbook(invalid, validateDocument = true, activate = true) }
                        await("invalid document rejection") { !vm.ui.value.libraryBusy && !vm.ui.value.workbookLoading }
                        assertEquals(prior + entry.id, library.list().map { it.id }.toSet())
                    }
                    screen.onActivity { vm.openWorkbookComments() }
                    await("saved copy opened by identity") {
                        vm.ui.value.openWorkbookId == entry.id && vm.ui.value.comments.open && !vm.ui.value.comments.loading
                    }
                    assertEquals(entry.displayName, vm.ui.value.comments.workbookName)
                    assertArrayEquals(bytes, library.fileOf(entry).readBytes())
                }
            } finally {
                library.list().filter { it.id !in prior && it.local?.uri == uri.toString() }
                    .forEach { library.remove(it.id) }
            }
        }
    }
}

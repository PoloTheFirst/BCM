// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import com.bookcovermatcher.AfterSaveAction

import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.WorkbookRecordController
import com.bookcovermatcher.core.excel.WorkbookRecordWriter
import com.bookcovermatcher.data.DocumentWorkbookImport
import com.bookcovermatcher.data.ImportResult
import com.bookcovermatcher.data.LocalWorkbookSource
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.StagedWorkbook
import com.bookcovermatcher.data.WorkbookFiles
import com.bookcovermatcher.data.WorkbookLibrary
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** An API 36 emulator, the system Files picker and a single, test-owned Downloads entry. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 36, maxSdkVersion = 36)
class WritableDocumentDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val resolver = context.contentResolver

    private fun bytes(uri: Uri) = requireNotNull(resolver.openInputStream(uri)).use { it.readBytes() }

    private fun named(node: AccessibilityNodeInfo?, name: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.text?.toString() == name || node.contentDescription?.toString() == name) return node
        for (i in 0 until node.childCount) named(node.getChild(i), name)?.let { return it }
        return null
    }

    /** Only click the exact random filename. Do not select the first row or reuse an earlier grant. */
    private suspend fun pick(screen: ActivityScenario<MainActivity>, name: String): Uri {
        val result = CompletableDeferred<Uri?>()
        val folder = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents",
            "primary:${Environment.DIRECTORY_DOWNLOADS}")
        screen.onActivity { activity ->
            activity.activityResultRegistry.register(name, ActivityResultContracts.StartActivityForResult()) {
                result.complete(it.data?.data)
            }.launch(com.bookcovermatcher.ui.OpenWorkbookDocument.createIntent(activity, arrayOf("*/*"))
                .putExtra(DocumentsContract.EXTRA_INITIAL_URI, folder))
        }
        return withTimeout(20_000) {
            while (!result.isCompleted) {
                val root = instrumentation.uiAutomation.rootInActiveWindow
                if (root?.packageName?.toString()?.endsWith(".documentsui") == true) {
                    val row = named(root, name)
                    val target = generateSequence(row) { it.parent }.firstOrNull { it.isClickable && it.isEnabled }
                    if (target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) break
                }
                delay(100)
            }
            requireNotNull(result.await()) { "Files did not return the test document" }
        }
    }

    @Test fun confirmedRecordUpdatesOnlyTheSelectedDownloadsWorkbook() {
        assumeTrue("Run only on the disposable API 36 Android emulator",
            Build.VERSION.SDK_INT == 36 && Build.HARDWARE in setOf("ranchu", "goldfish"))
        val name = "bcm-${UUID.randomUUID().toString().take(12)}.xlsx"
        val original = syntheticWorkbook()
        val media = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        try {
            requireNotNull(resolver.openOutputStream(media, "wt")).use { it.write(original) }
            assertEquals(1, resolver.update(media, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null))
            ActivityScenario.launch(MainActivity::class.java).use { screen ->
                runBlocking {
                    val uri = pick(screen, name)
                    assertTrue(DocumentsContract.isDocumentUri(context, uri))
                    assertTrue(uri.authority in setOf("com.android.externalstorage.documents", "com.android.providers.downloads.documents"))
                    assertEquals(name, WorkbookFiles.displayName(context, uri))
                    assertArrayEquals(original, bytes(uri))
                    assertFalse(resolver.persistedUriPermissions.any { it.uri == uri })
                    val scratch = kotlin.io.path.createTempDirectory(context.cacheDir.toPath(), "bcm-saf-").toFile()
                    try {
                        withTimeout(30_000) { updateAndVerify(scratch, uri, media, name, original) }
                    } finally {
                        LocalWorkbookSource(context).releaseIfUnused(uri.toString(), emptyList())
                        scratch.deleteRecursively()
                    }
                    assertFalse(resolver.persistedUriPermissions.any { it.uri == uri })
                }
            }
        } finally {
            // Delete only the MediaStore item returned by our own insert, never a picker result.
            assertEquals(1, resolver.delete(media, null, null))
        }
    }

    private suspend fun updateAndVerify(dir: File, uri: Uri, media: Uri, name: String, original: ByteArray) = coroutineScope {
        val library = WorkbookLibrary(File(dir, "library"))
        val link = LocalWorkbookSource(context).capture(uri, name)
        assertTrue(resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && it.isWritePermission })
        val imported = DocumentWorkbookImport.import(requireNotNull(resolver.openInputStream(uri)), name, dir, library, link)
        val source = (imported as ImportResult.Added).workbook
        val staged = StagedWorkbook(library.fileOf(source), name, source.sizeBytes, source.sha256, source.id)
        val saved = CompletableDeferred<SavedWorkbook>()
        val continuation = CompletableDeferred<AfterSaveAction>()
        val controller = WorkbookRecordController(context, CoroutineScope(coroutineContext + Dispatchers.Main.immediate), library) {
                entry, _, _, action -> continuation.complete(action); saved.complete(entry)
        }
        val title = "Night harbor & stars"
        withContext(Dispatchers.Main) {
            controller.open(staged, "xlsx", null, null, null, null, null, null)
        }
        val draft = requireNotNull(controller.ui.first { it != null && !it.busy })
        assertNull(draft.error)
        assertEquals(source.id, draft.linked?.id)
        withContext(Dispatchers.Main) {
            controller.change(0, title)
            controller.change(1, "Rin")
            controller.reviewCloud()
            val checked = controller.ui.first { it == null || !it.busy }
            assertTrue(checked?.error, checked?.cloudReview == true)
            controller.afterSave(AfterSaveAction.SCAN_COVER)
            assertTrue(controller.ui.value?.cloudReview == true)
            controller.afterSave(AfterSaveAction.VIEW_RECORD)
            controller.change(1, "Temporary")
            assertFalse(controller.ui.value!!.cloudReview)
            controller.requestUpdate(null) { error("The changed draft needs a fresh review") }
            assertFalse(controller.ui.value!!.busy)
            controller.change(1, "Rin")
            controller.reviewCloud()
            assertTrue(controller.ui.first { it == null || !it.busy }?.cloudReview == true)
            controller.keepEditing()
            controller.requestUpdate(null) { error("Unexpected cloud authorization") }
            assertFalse(controller.ui.value!!.busy)
        }
        assertArrayEquals(original, bytes(media))
        assertArrayEquals(original, library.fileOf(source).readBytes())
        withContext(Dispatchers.Main) {
            controller.reviewCloud()
            val checked = controller.ui.first { it == null || !it.busy }
            assertTrue(checked?.error, checked?.cloudReview == true)
            controller.afterSave(AfterSaveAction.PICK_IMAGE)
            controller.requestUpdate(null) { error("Unexpected cloud authorization") }
        }
        val finished = controller.ui.first { it == null || !it.busy }
        assertNull(finished?.error, finished)
        val updated = saved.await()
        assertEquals(AfterSaveAction.PICK_IMAGE, continuation.await())
        assertEquals(source.id, updated.id)
        assertEquals(link, updated.local)
        assertNotEquals(source.sha256, updated.sha256)
        assertEquals(updated.id, library.list().single().id)

        val readback = bytes(media)
        assertArrayEquals(readback, bytes(uri))
        assertArrayEquals(readback, library.fileOf(updated).readBytes())
        val reopened = File(dir, "readback.xlsx").apply { writeBytes(readback) }
        val sheet = WorkbookRecordWriter.inspect(reopened).single()
        assertEquals(1, sheet.records.size)
        assertEquals(title, sheet.existingValues(1)[0])
        assertEquals("Rin", sheet.existingValues(1)[1])

        // Reopen this exact revision and alter a field on the saved row. It must not append a duplicate.
        val revision = StagedWorkbook(library.fileOf(updated), name, updated.sizeBytes, updated.sha256, updated.id)
        withContext(Dispatchers.Main) {
            controller.open(revision, "xlsx", sheet.sheet.name, null, null, null, null, null, editRow = 1)
        }
        val edit = requireNotNull(controller.ui.first { it != null && !it.busy })
        assertNull(edit.error)
        assertEquals(title, edit.values[0])
        withContext(Dispatchers.Main) {
            controller.change(1, "Jun")
            controller.reviewCloud()
            val checked = controller.ui.first { it == null || !it.busy }
            assertTrue(checked?.error, checked?.cloudReview == true)
            controller.requestUpdate(null) { error("Unexpected cloud authorization") }
        }
        val final = controller.ui.first { it == null || !it.busy }
        assertNull(final?.error, final)
        val altered = bytes(media)
        assertArrayEquals(altered, bytes(uri))
        assertArrayEquals(altered, library.fileOf(library.list().single()).readBytes())
        reopened.writeBytes(altered)
        val changed = WorkbookRecordWriter.inspect(reopened).single()
        assertEquals(1, changed.records.size)
        assertEquals(title, changed.existingValues(1)[0])
        assertEquals("Jun", changed.existingValues(1)[1])
    }
}

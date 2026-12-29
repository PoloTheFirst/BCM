// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.content.ContentValues
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.core.excel.WorkbookRecordWriter
import com.bookcovermatcher.data.LocalWorkbookSource
import com.bookcovermatcher.data.WorkbookFiles
import com.bookcovermatcher.data.WorkbookLibrary
import com.bookcovermatcher.data.launchKey
import com.bookcovermatcher.online.syntheticWorkbook
import com.bookcovermatcher.ui.OpenWorkbookDocument
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt in with -e nextCoverTest true on a disposable offline emulator. No gallery item is opened. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 36, maxSdkVersion = 36)
class NextCoverPickerDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext
    private val resolver = context.contentResolver

    private fun bytes(uri: Uri) = requireNotNull(resolver.openInputStream(uri)).use { it.readBytes() }

    private fun named(node: AccessibilityNodeInfo?, name: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.text?.toString() == name || node.contentDescription?.toString() == name) return node
        for (i in 0 until node.childCount) named(node.getChild(i), name)?.let { return it }
        return null
    }

    private suspend fun selectFixture(screen: ActivityScenario<MainActivity>, name: String): Uri {
        val result = CompletableDeferred<Uri?>()
        val folder = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents",
            "primary:${Environment.DIRECTORY_DOWNLOADS}")
        screen.onActivity { activity ->
            activity.activityResultRegistry.register(name, ActivityResultContracts.StartActivityForResult()) {
                result.complete(it.data?.data)
            }.launch(OpenWorkbookDocument.createIntent(activity, arrayOf("*/*"))
                .putExtra(DocumentsContract.EXTRA_INITIAL_URI, folder))
        }
        return withTimeout(25_000) {
            while (!result.isCompleted) {
                val root = inst.uiAutomation.rootInActiveWindow
                if (root?.packageName?.toString()?.endsWith(".documentsui") == true) {
                    val target = generateSequence(named(root, name)) { it.parent }
                        .firstOrNull { it.isClickable && it.isEnabled }
                    if (target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) break
                }
                delay(100)
            }
            requireNotNull(result.await()) { "Files did not return the fixture" }
        }
    }

    private fun photoPickerVisible(): Boolean {
        val owner = inst.uiAutomation.rootInActiveWindow?.packageName?.toString() ?: return false
        return owner.endsWith(".providers.media.module") || owner.endsWith(".photopicker") ||
            owner == "com.android.providers.media"
    }

    @Test fun verifiedAppendOpensOneImagePickerAndCancelPreservesTheSavedRow() = checkNext(false)

    @Test fun returnedPhotoSurvivesRecreationAndKeepsTheNextDraftOnTheSavedSheet() = checkNext(true)

    private fun checkNext(withPhoto: Boolean) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("nextCoverTest") == "true")
        assumeTrue(Build.HARDWARE in setOf("ranchu", "goldfish"))
        assumeTrue(Settings.Global.getInt(resolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1)
        val name = "bcm-next-${UUID.randomUUID().toString().take(10)}.xlsx"
        val original = syntheticWorkbook()
        val library = WorkbookLibrary(File(context.filesDir, "workbooks"))
        val existing = library.list().map { it.id }.toSet()
        var ownedDocument: Uri? = null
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
                    val uri = selectFixture(screen, name)
                    assertTrue(uri.authority in setOf("com.android.externalstorage.documents", "com.android.providers.downloads.documents"))
                    assertEquals(name, WorkbookFiles.displayName(context, uri))
                    assertArrayEquals(original, bytes(uri))
                    assertFalse(resolver.persistedUriPermissions.any { it.uri == uri })
                    ownedDocument = uri
                    withTimeout(50_000) { verifyJourney(screen, library, name, uri, media, original, withPhoto) }
                }
            }
        } finally {
            ownedDocument?.let { uri ->
                library.list().filter { it.id !in existing && it.local?.uri == uri.toString() && it.originalName == name }
                    .forEach { library.remove(it.id) }
                LocalWorkbookSource(context).releaseIfUnused(uri.toString(), library.list())
            }
            // Only the MediaStore item inserted above, never the URI supplied by Files.
            assertEquals(1, resolver.delete(media, null, null))
        }
    }

    private suspend fun verifyJourney(
        screen: ActivityScenario<MainActivity>, library: WorkbookLibrary, name: String,
        uri: Uri, media: Uri, original: ByteArray, withPhoto: Boolean,
    ) {
        lateinit var vm: MainViewModel
        screen.onActivity {
            vm = ViewModelProvider(it)[MainViewModel::class.java]
            vm.importWorkbook(uri, validateDocument = true, activate = true)
        }
        val opened = vm.ui.first { !it.workbookLoading && it.workbook?.name == name }
        val before = library.list().single { it.local?.uri == uri.toString() }
        assertEquals(before.launchKey(), opened.workbook?.savedKey)
        assertFalse(opened.cameraWanted)
        val title = "Night harbor"
        screen.onActivity { vm.openRecordEditor(title = title, author = "Rin") }
        val draft = requireNotNull(vm.records.ui.first { it != null && !it.busy })
        assertNull(draft.error)
        assertEquals(before.id, draft.linked?.id)
        assertTrue(draft.linked?.local?.uri == uri.toString())
        // A real system picker handles cancellation. For success, return only a private
        // synthetic fixture through the same Activity Result contract, never a user's photos.
        val photo = if (withPhoto) File.createTempFile("picked-cover-", ".png", context.cacheDir) else null
        val response = photo?.let { image ->
            val bitmap = Bitmap.createBitmap(160, 240, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(Color.rgb(24, 97, 166))
                image.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
            Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(image)))
        }
        val picker = inst.addMonitor(IntentFilter(MediaStore.ACTION_PICK_IMAGES).apply {
            addDataType("image/*")
        }, response, withPhoto)
        try {
            screen.onActivity {
                vm.records.change(0, title)
                vm.records.change(1, "Rin")
                vm.records.reviewCloud()
            }
            val review = requireNotNull(vm.records.ui.first { it == null || !it.busy })
            assertTrue(review.error, review.cloudReview)
            screen.onActivity { vm.records.afterSave(AfterSaveAction.PICK_IMAGE) }
            assertEquals(AfterSaveAction.PICK_IMAGE, vm.records.ui.value?.afterSave)
            assertEquals(0, picker.hits)
            assertArrayEquals(original, bytes(media))
            screen.onActivity { vm.records.requestUpdate(null) { error("Unexpected cloud authorization") } }
            val finished = vm.records.ui.first { it == null || !it.busy }
            assertNull(finished?.error, finished)
            withTimeout(20_000) {
                if (withPhoto) vm.cropReview.first { it != null }
                else while (!photoPickerVisible()) delay(100)
            }
            assertEquals("Expected one system image picker", 1, picker.hits)
            val updated = requireNotNull(library.byId(before.id))
            assertNotEquals(before.sha256, updated.sha256)
            assertEquals(before.launchKey(), updated.launchKey())
            val readback = bytes(media)
            assertArrayEquals(readback, bytes(uri))
            assertArrayEquals(readback, library.fileOf(updated).readBytes())
            val sheet = WorkbookRecordWriter.inspect(library.fileOf(updated)).single()
            assertEquals(1, sheet.records.size)
            assertEquals(title, sheet.existingValues(1)[0])
            assertEquals("Rin", sheet.existingValues(1)[1])
            if (!withPhoto) {
                assertTrue(photoPickerVisible())
                assertTrue(inst.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
                withTimeout(12_000) {
                    while (inst.uiAutomation.rootInActiveWindow?.packageName?.toString() != context.packageName) delay(100)
                }
            }
            inst.waitForIdleSync()
            screen.recreate()
            screen.onActivity {
                assertSame(vm, ViewModelProvider(it)[MainViewModel::class.java])
                assertEquals(sheet.sheet.name, vm.nextCoverRequests.sheet?.resolve(updated))
            }
            inst.waitForIdleSync()
            if (photo != null) {
                val review = requireNotNull(vm.cropReview.value)
                assertEquals(photo.name, review.name)
                assertEquals(160, review.image.width)
                assertEquals(240, review.image.height)
                screen.onActivity { vm.finishCrop(review.image) }
                vm.ui.first { it.target != null && !it.coverLoading }
            }
            val home = vm.ui.value
            assertEquals(AppTab.HOME, home.tab)
            assertEquals(updated.launchKey(), home.workbook?.savedKey)
            assertFalse(home.cameraWanted || home.cameraLive || home.coverLoading)
            assertEquals(opened.cameraRestart, home.cameraRestart)
            assertEquals(withPhoto, home.target != null)
            assertNull(vm.cropReview.value)
            assertNull(vm.nextCoverRequests.pending.value)
            assertNull(vm.records.ui.value)
            assertEquals("Cancellation or recreation relaunched the picker", 1, picker.hits)
            screen.onActivity { vm.openRecordEditor() }
            val next = requireNotNull(vm.records.ui.first { it != null && !it.busy })
            assertNull(next.error)
            assertEquals(updated.id, next.linked?.id)
            assertEquals(updated.sha256, next.source.sha256)
            assertEquals(sheet.sheet.name, next.sheet?.sheet?.name)
            assertEquals(sheet.row, next.sheet?.row)
            assertEquals(withPhoto, next.cover != null)
            screen.onActivity { vm.records.close() }
            assertArrayEquals(readback, bytes(media))
            assertArrayEquals(readback, bytes(uri))
            assertArrayEquals(readback, library.fileOf(updated).readBytes())
            assertEquals(1, picker.hits)
        } finally {
            inst.removeMonitor(picker)
            photo?.delete()
            if (picker.hits > 0 && photoPickerVisible()) {
                inst.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            }
        }
    }
}

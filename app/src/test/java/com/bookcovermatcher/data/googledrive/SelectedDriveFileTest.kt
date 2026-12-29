// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data.googledrive

import com.bookcovermatcher.DrivePickerTarget
import com.bookcovermatcher.core.TestWorkbooks
import com.bookcovermatcher.core.net.FakeConnectivityMonitor
import com.bookcovermatcher.core.remote.*
import com.bookcovermatcher.data.*
import com.bookcovermatcher.data.onedrive.SafeWorkbookDownload
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class SelectedDriveFileTest {
    private val directory = Files.createTempDirectory("selected-drive-file").toFile()
    private val library = WorkbookLibrary(directory)
    private val source = FakeRemoteWorkbookSource()
    private val session = GoogleDriveSession(
        source, FakeConnectivityMonitor(true), library, SafeWorkbookDownload(directory),
    )
    private val picker = SelectedDriveFile(source, session, library)
    private val item = RemoteItem("file-1", "Books.xlsx", false, eTag = "version:1", lastModified = 100L)

    @After fun cleanup() {
        directory.deleteRecursively()
        assertTrue("Picker must never list folders", source.listingRequests.isEmpty())
    }

    private fun workbook(sheet: String) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            mapOf(
                "[Content_Types].xml" to "<Types/>",
                "xl/workbook.xml" to TestWorkbooks.workbook(sheet to 1),
                "xl/_rels/workbook.xml.rels" to TestWorkbooks.workbookRels(1),
                "xl/worksheets/sheet1.xml" to "<worksheet/>",
            ).forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name).apply { time = 0L })
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private suspend fun open(meta: RemoteItem = item, previous: SavedWorkbook? = null): SavedWorkbook {
        source.probeResult = RemoteResult.Ok(RemoteState.Present(meta))
        val outcome = picker.open(meta.id, previous) as GoogleDriveImportOutcome.Imported
        return library.byId(outcome.workbookId)!!
    }

    @Test fun existingVersionOrChecksumUsesTheSameLocalWorkbookWithoutDownload() = runBlocking {
        source.content = workbook("First")
        val first = open()
        assertTrue(SelectedDriveFile.isPickerLink(first))
        assertEquals("picker:file", first.remote?.accountKey)
        assertEquals(item.id, first.remote?.itemId)
        assertEquals(GoogleDriveImportOutcome.Imported(first.id, first.displayName, true), picker.open(item.id, first))
        assertEquals(first, open())
        assertEquals(1, source.downloadRequests)
        val withChecksum = item.copy(id = "file-2", cTag = "hash", eTag = "md5:hash")
        source.content = workbook("Second")
        val second = open(withChecksum)
        assertEquals(second, open(withChecksum, second))
        assertEquals(2, source.downloadRequests)
        assertEquals(listOf("file-1", "file-1", "file-1", "file-2", "file-2"), source.probeRequests)
    }

    @Test fun sameLengthDamageDownloadsAnIntactCopyInsteadOfReusingTheIndexMatch() = runBlocking {
        source.content = workbook("First")
        val first = open()
        val damaged = source.content.clone().apply { this[lastIndex]++ }
        library.fileOf(first).writeBytes(damaged)
        val second = open(item, first)
        assertNotEquals(first.id, second.id)
        assertEquals(2, source.downloadRequests)
        assertArrayEquals(source.content, library.fileOf(second).readBytes())
        assertArrayEquals(damaged, library.fileOf(first).readBytes())
        assertEquals(second, open(item, second))
        assertEquals(2, source.downloadRequests)
    }

    @Test fun pickerRetryKeepsTheTappedSnapshotAfterRecreationAndRejectsChangedBindings() = runBlocking {
        source.content = workbook("First")
        val first = open()
        source.content = workbook("Next")
        val second = open(item.copy(eTag = "version:2"), first)
        val bytes = ByteArrayOutputStream()
        java.io.ObjectOutputStream(bytes).use { it.writeObject(DrivePickerTarget(first)) }
        val target = java.io.ObjectInputStream(bytes.toByteArray().inputStream()).use {
            it.readObject() as DrivePickerTarget
        }
        assertEquals(first, target.resolve(item.id, listOf(second, first)))
        assertNull(target.resolve(item.id, listOf(second)))
        assertNull(target.resolve("another", listOf(first)))
        assertNull(target.resolve(item.id, listOf(first.copy(sha256 = second.sha256))))
        assertNull(target.resolve(item.id, listOf(first.copy(importedAt = first.importedAt + 1))))
        assertNull(target.resolve(item.id, listOf(first, first)))
        assertEquals("Renamed", target.resolve(item.id, listOf(first.copy(displayName = "Renamed")))?.displayName)
        assertNull(target.resolve(item.id, listOf(first.copy(remote = first.remote!!.copy(itemId = "other")))))
        assertNull(target.resolve(item.id, listOf(first.copy(origin = WorkbookOrigin.LOCAL, remote = null))))
    }

    @Test fun changedAndUnknownVersionsLeaveEveryPreviousSnapshotIntact() = runBlocking {
        val oldBytes = workbook("First")
        source.content = oldBytes
        val first = open()
        source.content = workbook("Next")
        val newer = open(item.copy(eTag = "version:2"), first)
        assertNotEquals(first.id, newer.id)
        source.content = workbook("Last")
        val last = open(item.copy(eTag = null), newer)
        assertNotEquals(last.id, newer.id)
        assertEquals(3, source.downloadRequests)
        assertEquals(3, library.list().size)
        assertEquals(first, library.byId(first.id))
        assertArrayEquals(oldBytes, library.fileOf(first).readBytes())
    }

    @Test fun duplicateContentNeverRetargetsAnExistingLocalLink() = runBlocking {
        source.content = workbook("First")
        val existing = library.import(source.content.inputStream(), "Saved.xlsx") as ImportResult.Added
        val linked = library.setLocal(existing.workbook.id, LocalOrigin("content://test/1", "Files", true))!!
        val selected = open()
        assertNotEquals(linked.id, selected.id)
        assertTrue(SelectedDriveFile.isPickerLink(selected))
        assertEquals(item.id, selected.remote?.itemId)
        assertEquals(selected, open())
        val other = open(item.copy(id = "different-file"))
        assertNotEquals(selected.id, other.id)
        assertEquals("different-file", other.remote?.itemId)
        assertEquals(3, library.list().size)
        assertEquals(linked, WorkbookLibrary(directory).byId(linked.id))
        assertFalse(SelectedDriveFile.isPickerLink(linked))
        // No version to short-circuit on. Session dedup must also check the source identity.
        val again = open(item.copy(eTag = null))
        assertEquals(selected.id, again.id)
        assertEquals(3, library.list().size)
    }

    @Test fun invalidSelectionsOrRevokedAccessNeverDownload() = runBlocking {
        assertTrue(picker.open("") is GoogleDriveImportOutcome.Failed)
        assertTrue(source.probeRequests.isEmpty())
        for (state in listOf(RemoteState.Deleted, RemoteState.Missing,
            RemoteState.Present(item.copy(id = "wrong")), RemoteState.Present(item.copy(isFolder = true)),
            RemoteState.Present(item.copy(name = "Books.csv")))) {
            source.probeResult = RemoteResult.Ok(state)
            assertTrue(picker.open(item.id) is GoogleDriveImportOutcome.Failed)
        }
        source.probeResult = RemoteResult.Err(RemoteFailure.PermissionDenied)
        assertEquals(GoogleDriveImportOutcome.Failed(RemoteFailure.PermissionDenied), picker.open(item.id))
        assertEquals(0, source.downloadRequests)
        assertTrue(library.list().isEmpty())
    }

    @Test fun wrongIdCancelledOrInvalidRefreshKeepsTheOriginal() = runBlocking {
        source.content = workbook("First")
        val first = open()
        assertTrue(picker.open("other", first) is GoogleDriveImportOutcome.Failed)
        assertEquals(listOf(item.id), source.probeRequests)
        source.probeResult = RemoteResult.Ok(RemoteState.Present(item.copy(eTag = "version:2")))
        source.cancelAfterBytes = 1
        assertEquals(GoogleDriveImportOutcome.Cancelled, picker.open(item.id, first))
        source.cancelAfterBytes = null
        source.content = "invalid".toByteArray()
        assertTrue(picker.open(item.id, first) is GoogleDriveImportOutcome.Failed)
        assertEquals(listOf(first), library.list())
        assertFalse(directory.listFiles().orEmpty().any { it.name.endsWith(".part") })
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class DocumentWorkbookSourceTest {
    private val dir = Files.createTempDirectory("workbook-source").toFile()
    private val library = WorkbookLibrary(dir)
    private val bytes = byteArrayOf(80, 75, 3, 4) + ByteArray(90_000) { it.toByte() }
    private val file = (library.import(bytes.inputStream(), "Books.xlsx") as ImportResult.Added).workbook
    private val link = LocalOrigin("content://fixture/document/1", "Files / Books.xlsx", true)
    private val remote = RemoteOrigin("id", accountKey = "fixture", sizeBytes = file.sizeBytes, lastModified = 500L)

    @After fun cleanup() { dir.deleteRecursively() }

    @Test fun explicitRelinkConvertsOnlyTheChosenGoogleEntryAndRetainsItsOfflineCopy() = runBlocking {
        val google = library.setRemote(file.id, remote, WorkbookOrigin.GOOGLE_DRIVE)!!
        assertTrue(WorkbookSourceStatus.needsDriveRelink(google))
        assertTrue(WorkbookSourceStatus.needsDriveRelink(google.copy(remote = null)))
        val picker = google.copy(remote = remote.copy(accountKey = SelectedDriveFile.GRANT_KEY))
        assertFalse(WorkbookSourceStatus.needsDriveRelink(picker))
        assertFalse(WorkbookSourceStatus.needsDriveRelink(file))
        assertNull(library.setLocal(google.id, link))
        val sameBytes = (library.saveRecordCopy(bytes.inputStream(), "Other.xlsx") as ImportResult.Added).workbook
        library.setPinned(file.id, true)
        library.rename(file.id, "My books")
        val hash = WorkbookSourceStatus.documentHash(bytes.inputStream(), google.sizeBytes)!!
        val updated = library.relinkDocument(google, link, hash)!!
        assertTrue(updated.pinned)
        assertEquals("My books", updated.displayName)
        assertEquals(file.id, updated.id)
        assertEquals(file.sha256, updated.sha256)
        assertNull(updated.remote)
        assertEquals(WorkbookOrigin.LOCAL, updated.origin)
        assertEquals(link, updated.local)
        val reopened = WorkbookLibrary(dir)
        assertEquals(updated, reopened.byId(file.id))
        assertEquals(sameBytes, reopened.byId(sameBytes.id))
        assertArrayEquals(bytes, reopened.fileOf(updated).readBytes())
    }

    @Test fun damagedLocalCopyCannotBeRelinkedOrReusedByItsOldDigest() {
        val original = library.setLocal(file.id, link)!!
        val damaged = bytes.clone().apply { this[lastIndex]++ }
        library.fileOf(original).writeBytes(damaged)
        assertNull(library.relinkDocument(original, link.copy(uri = "content://fixture/document/2"), original.sha256))
        val saved = library.importDocument(bytes.inputStream(), "Books.xlsx", link) as ImportResult.Added
        assertNotEquals(original.id, saved.workbook.id)
        assertArrayEquals(bytes, library.fileOf(saved.workbook).readBytes())
        assertArrayEquals(damaged, library.fileOf(original).readBytes())
        assertEquals(original, library.byId(file.id))
    }

    @Test fun newBytesMissingGrantsAndStaleTargetsCannotReplaceLinks() = runBlocking {
        val google = library.setRemote(file.id, remote, WorkbookOrigin.GOOGLE_DRIVE)!!
        val changed = bytes.clone().apply { this[lastIndex]++ }
        val hash = WorkbookSourceStatus.documentHash(changed.inputStream(), google.sizeBytes)!!
        assertNull(library.relinkDocument(google, link, hash))
        assertNull(library.relinkDocument(google, link.copy(retained = false), google.sha256))
        assertNull(library.relinkDocument(google, link.copy(uri = "file:///test"), google.sha256))
        assertEquals(google, WorkbookLibrary(dir).byId(file.id))
        val other = library.setRemote(file.id, remote.copy(itemId = "new"), WorkbookOrigin.GOOGLE_DRIVE)!!
        assertNull(library.relinkDocument(google, link, google.sha256))
        assertEquals(other, library.byId(file.id))
        val oneDrive = library.setRemote(file.id, remote, WorkbookOrigin.ONEDRIVE)!!
        assertFalse(WorkbookSourceStatus.needsDriveRelink(oneDrive))
        assertNull(library.relinkDocument(oneDrive, link, oneDrive.sha256))
        assertEquals(oneDrive, library.byId(file.id))
        assertArrayEquals(bytes, library.fileOf(file).readBytes())
    }

    @Test fun rescanDetectsSameLengthEditsEvenWhenProviderMetadataStaysFixed() = runBlocking {
        val linked = library.setLocal(file.id, link)!!
        suspend fun scan(data: ByteArray) = WorkbookSourceStatus.checkDocument(link, { true }) {
            WorkbookSourceStatus.compareDocument(linked, data.inputStream())
        }
        assertTrue(scan(bytes).verified)
        val changed = bytes.clone().apply { this[lastIndex]++ }
        val checked = scan(changed)
        assertTrue(checked.changed)
        assertFalse(checked.verified)
        assertNotNull(checked.checkedAt)
        assertTrue(scan(bytes.copyOf(bytes.size - 1)).changed)
        assertTrue(scan(bytes + 1.toByte()).changed)
        assertEquals(linked, WorkbookLibrary(dir).byId(file.id))
        assertArrayEquals(bytes, library.fileOf(linked).readBytes())
    }

    @Test fun lostGrantOrUnavailableProviderKeepsSavedContentAndReportsNoUpgrade() = runBlocking {
        val linked = library.setLocal(file.id, link)!!
        val lost = WorkbookSourceStatus.checkDocument(link, { false }) { error("must not open") }
        assertTrue(lost.text.contains("revoked"))
        val temporary = WorkbookSourceStatus.checkDocument(link.copy(retained = false), { false }) { error("must not open") }
        assertTrue(temporary.text.contains("not retained"))
        val denied = WorkbookSourceStatus.checkDocument(link, { true }) { throw SecurityException() }
        val missing = WorkbookSourceStatus.checkDocument(link, { true }) { throw FileNotFoundException() }
        val failed = WorkbookSourceStatus.compareDocument(linked, null)
        for (observation in listOf(lost, temporary, denied, missing, failed)) {
            assertFalse(observation.changed)
            assertFalse(observation.verified)
        }
        assertEquals(linked, WorkbookLibrary(dir).byId(file.id))
        assertArrayEquals(bytes, library.fileOf(linked).readBytes())
    }

    @Test fun cancellationClosesTheProviderStreamAndIsNeverReportedAsAChange() = runBlocking {
        var closed = false
        val stream = object : ByteArrayInputStream(bytes) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = throw CancellationException()
            override fun close() { closed = true }
        }
        try {
            WorkbookSourceStatus.checkDocument(link, { true }) { WorkbookSourceStatus.compareDocument(file, stream) }
            fail("cancellation was swallowed")
        } catch (_: CancellationException) {
            assertTrue(closed)
        }
    }
}

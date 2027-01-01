// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import com.bookcovermatcher.WorkbookRecordUi
import com.bookcovermatcher.core.TestWorkbooks
import com.bookcovermatcher.core.excel.RecordIssue
import com.bookcovermatcher.core.excel.RecordSheet
import com.bookcovermatcher.core.excel.comments.*
import com.bookcovermatcher.core.remote.AccessToken
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloudRecordSyncTest {
    @get:Rule val temp = TemporaryFolder()
    private val token = AccessToken.of("synthetic")
    private val library by lazy { WorkbookLibrary(temp.newFolder()) }
    private val revised by lazy { temp.newFile("record.tmp").apply { writeBytes(TestWorkbooks.xlsxBytes("Revised")) } }

    private fun original(origin: WorkbookOrigin): SavedWorkbook {
        val added = library.saveRecordCopy(TestWorkbooks.xlsxBytes("Old").inputStream(), "Books.xlsx") as ImportResult.Added
        val account = if (origin == WorkbookOrigin.ONEDRIVE) "microsoft:account" else SelectedDriveFile.GRANT_KEY
        return library.setRemote(added.workbook.id, RemoteOrigin("abc", accountKey = account), origin)!!
    }

    private suspend fun recover(sync: CloudRecordSync, entry: SavedWorkbook): RecordRecovery = try {
        sync.update(entry, revised, token) { true }
        throw AssertionError("An unconfirmed update must not report success")
    } catch (issue: RecordRecovery) { issue }

    @Test fun oneDriveBackgroundCheckDoesNotInvalidateAnOpenForm() = runBlocking {
        val source = original(WorkbookOrigin.ONEDRIVE)
        val link = source.remote!!
        library.setRemote(source.id, link.copy(checkedAt = 1200))
        val sync = CloudRecordSync(library) { _, _, _, _, current ->
            library.setRemote(source.id, link.copy(checkedAt = 1400))
            assertTrue(current())
            CloudRecordResult.Written(link.copy(eTag = "new"))
        }
        val updated = sync.update(source, revised, token) { true }
        assertEquals("new", updated.remote?.eTag)
        assertArrayEquals(revised.readBytes(), library.fileOf(updated).readBytes())
    }

    @Test fun checkTimestampToleranceDoesNotRelaxRevisionChecks() = runBlocking {
        val source = original(WorkbookOrigin.ONEDRIVE)
        val changed = source.remote!!.copy(checkedAt = 1200, eTag = "other")
        library.setRemote(source.id, changed)
        val sync = CloudRecordSync(library) { _, _, _, _, _ -> error("Upload should not start") }
        try {
            sync.update(source, revised, token) { true }
            fail("Revision changed")
        } catch (issue: RecordIssue) {
            assertFalse(issue is RecordRecovery)
        }
        assertEquals(changed, library.byId(source.id)?.remote)
    }

    @Test fun uncertainUpdatesKeepOneIndependentVerifiedRevisionWithoutRebindingOrShadowing() = runBlocking {
        val source = original(WorkbookOrigin.GOOGLE_DRIVE)
        val existing = (library.saveRecordCopy(TestWorkbooks.xlsxBytes("Other").inputStream(),
            "Recovered revision.xlsx") as ImportResult.Added).workbook
        val duplicate = (library.saveRecordCopy(revised.inputStream(), "Different cloud file.xlsx") as ImportResult.Added).workbook
        val linked = library.setRemote(duplicate.id, source.remote!!.copy(itemId = "another"), source.origin)!!
        val originalBytes = library.fileOf(source).readBytes()
        var calls = 0
        val sync = CloudRecordSync(library) { _, _, _, _, _ ->
            calls++
            CloudRecordResult.Failed("Unverified", mayHaveWritten = true)
        }
        val first = recover(sync, source)
        assertEquals(1, calls)
        val copy = requireNotNull(library.byId(requireNotNull(first.recoveryId)))
        assertEquals("Recovered revision 2.xlsx", copy.displayName)
        assertTrue(first.message.orEmpty().contains(copy.displayName))
        assertEquals(WorkbookOrigin.LOCAL, copy.origin)
        assertNull(copy.remote)
        assertNull(copy.local)
        assertFalse(copy.pinned)
        assertArrayEquals(revised.readBytes(), library.fileOf(copy).readBytes())
        assertEquals(first.recoveryId, recover(sync, source).recoveryId)
        assertEquals(2, calls)
        assertEquals(setOf(existing, linked, source, copy), library.list().toSet())
        assertArrayEquals(originalBytes, library.fileOf(source).readBytes())
    }

    @Test fun aDefiniteRejectionKeepsOnlyTheOriginalAndTheDraft() = runBlocking {
        val source = original(WorkbookOrigin.ONEDRIVE)
        val sync = CloudRecordSync(library) { _, _, _, _, _ -> CloudRecordResult.Failed("Conflict") }
        try {
            sync.update(source, revised, token) { true }
            fail("Expected conflict")
        } catch (issue: RecordIssue) {
            assertFalse(issue is RecordRecovery)
            assertEquals("Conflict", issue.message)
        }
        assertEquals(listOf(source), library.list())
    }

    @Test fun anAcceptedWriteWithAChangedLinkNeverInstallsOverTheNewBinding() = runBlocking {
        val source = original(WorkbookOrigin.ONEDRIVE)
        val moved = source.remote!!.copy(itemId = "moved")
        val originalBytes = library.fileOf(source).readBytes()
        val sync = CloudRecordSync(library) { _, _, _, _, _ ->
            library.setRemote(source.id, moved, source.origin)
            CloudRecordResult.Written(source.remote.copy(eTag = "fresh"))
        }
        val issue = recover(sync, source)
        assertNotNull(issue.recoveryId)
        assertEquals(moved, library.byId(source.id)?.remote)
        assertArrayEquals(originalBytes, library.fileOf(source).readBytes())
        assertArrayEquals(revised.readBytes(), library.fileOf(library.byId(issue.recoveryId!!)!!).readBytes())
    }

    @Test fun aDifferentTemporaryFileCannotReplaceTheSourceOrBecomeARecoveryCopy() = runBlocking {
        val source = original(WorkbookOrigin.GOOGLE_DRIVE)
        val originalBytes = library.fileOf(source).readBytes()
        val sync = CloudRecordSync(library) { _, _, file, _, _ ->
            file.writeBytes(TestWorkbooks.xlsxBytes("Different"))
            CloudRecordResult.Written(source.remote!!.copy(eTag = "fresh"))
        }
        val issue = recover(sync, source)
        assertNull(issue.recoveryId)
        assertTrue(issue.message.orEmpty().contains("separate copy"))
        assertEquals(listOf(source), library.list())
        assertArrayEquals(originalBytes, library.fileOf(source).readBytes())
    }

    @Test fun simultaneousSubmissionsForTheSameItemAreNotQueuedOrRepeated() = runBlocking {
        val source = original(WorkbookOrigin.ONEDRIVE)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val first = CloudRecordSync(library) { _, _, _, _, _ ->
            calls++
            started.complete(Unit)
            release.await()
            CloudRecordResult.Written(source.remote!!.copy(eTag = "fresh"))
        }
        val second = CloudRecordSync(library) { _, _, _, _, _ ->
            throw AssertionError("The second request reached the provider")
        }
        val pending = async { first.update(source, revised, token) { true } }
        started.await()
        try {
            second.update(source, revised, token) { true }
            fail("Expected a concurrent submission to be rejected")
        } catch (issue: RecordIssue) {
            assertTrue(issue.message.orEmpty().contains("already in progress"))
        } finally {
            release.complete(Unit)
        }
        assertEquals(source.id, pending.await().id)
        assertEquals(1, calls)
    }

    @Test fun validatedReceiptsKeepTheSameBindingForTheNextScan() = runBlocking {
        for (provider in listOf(WorkbookOrigin.GOOGLE_DRIVE, WorkbookOrigin.ONEDRIVE)) {
            val entry = original(provider)
            val sync = CloudRecordSync(library) { source, candidate, bytes, _, current ->
                assertTrue(current())
                assertEquals(entry, source)
                assertNotEquals(candidate.id, source.id)
                assertEquals(candidate.sha256, WorkbookSourceStatus.documentHash(bytes.inputStream(), bytes.length()))
                CloudRecordResult.Written(source.remote!!.copy(eTag = "fresh"))
            }
            val saved = sync.update(entry, revised, token) { true }
            assertEquals(entry.id, saved.id)
            assertEquals(provider, saved.origin)
            assertEquals("fresh", saved.remote?.eTag)
            assertEquals(saved, library.byId(entry.id))
            assertArrayEquals(revised.readBytes(), library.fileOf(saved).readBytes())
        }
    }

    private suspend fun verifiedRecord(origin: WorkbookOrigin): SavedWorkbook {
        val source = original(origin)
        return CloudRecordSync(library) { _, candidate, _, _, _ ->
            CloudRecordResult.Written(source.remote!!.copy(
                eTag = "fresh", sizeBytes = candidate.sizeBytes, syncedAt = 1200L, checkedAt = 1200L,
            ))
        }.update(source, revised, token) { true }
    }

    @Test fun verifiedRecordUsesProviderReceiptWithoutAnotherCheck() = runBlocking {
        val drive = verifiedRecord(WorkbookOrigin.GOOGLE_DRIVE)
        assertEquals(SourceObservation("Up to date with Drive", 1200L, verified = true),
            drive.verifiedRecordObservation(library.byId(drive.id), null))
        val oneDrive = verifiedRecord(WorkbookOrigin.ONEDRIVE)
        assertEquals(SourceObservation("Up to date with OneDrive", 1200L, verified = true),
            oneDrive.verifiedRecordObservation(library.byId(oneDrive.id), "microsoft:account"))
        assertNull(oneDrive.verifiedRecordObservation(oneDrive, null))
        assertNull(oneDrive.verifiedRecordObservation(oneDrive, "microsoft:other"))
    }

    @Test fun verifiedRecordCannotDescribeAReplacedOrRelinkedWorkbook() = runBlocking {
        val saved = verifiedRecord(WorkbookOrigin.GOOGLE_DRIVE)
        val receipt = requireNotNull(saved.remote)
        assertNull(saved.verifiedRecordObservation(null, null))
        assertNull(saved.verifiedRecordObservation(saved.copy(id = "other"), null))
        assertNull(saved.verifiedRecordObservation(saved.copy(sha256 = "different"), null))
        assertNull(saved.verifiedRecordObservation(saved.copy(remote = receipt.copy(itemId = "other")), null))
        assertNull(saved.verifiedRecordObservation(saved.copy(remote = receipt.copy(eTag = "newer")), null))
    }

    @Test fun localCopiesAndIncompleteReceiptsNeverShowACloudWrite() = runBlocking {
        val saved = verifiedRecord(WorkbookOrigin.GOOGLE_DRIVE)
        val receipt = requireNotNull(saved.remote)
        for (entry in listOf(
            saved.copy(origin = WorkbookOrigin.LOCAL, remote = null),
            saved.copy(remote = receipt.copy(accountKey = "google:legacy")),
            saved.copy(remote = receipt.copy(checkedAt = null)),
            saved.copy(remote = receipt.copy(syncedAt = null)),
            saved.copy(remote = receipt.copy(checkedAt = 1300L)),
            saved.copy(remote = receipt.copy(sizeBytes = saved.sizeBytes + 1)),
        )) assertNull(entry.verifiedRecordObservation(entry, null))
    }

    @Test fun rejectChangedBindingRevocationProviderErrorsAndMismatchedReceipts() = runBlocking {
        val entry = original(WorkbookOrigin.GOOGLE_DRIVE)
        var sent = 0
        val sync = CloudRecordSync(library) { _, _, _, _, _ ->
            sent++
            if (sent == 1) CloudRecordResult.Failed("Conflict")
            else CloudRecordResult.Written(entry.remote!!.copy(itemId = "unrelated"))
        }
        suspend fun fails(valid: Boolean) {
            try { sync.update(entry, revised, token) { valid }; fail("Rejected an unsafe upload") }
            catch (_: RecordIssue) { assertEquals(entry.sha256, library.byId(entry.id)?.sha256) }
        }
        fails(false)
        assertEquals(0, sent)
        fails(true)
        fails(true)
        library.setRemote(entry.id, entry.remote!!.copy(itemId = "different"), entry.origin)
        fails(true)
        assertEquals(2, sent)
        assertFalse(entry.copy(origin = WorkbookOrigin.LOCAL).canUpdateCloud())
        assertFalse(entry.copy(remote = entry.remote.copy(accountKey = "google:legacy")).canUpdateCloud())
    }

    @Test fun onlyExplicitCompatibleFieldsCanFillBlankCells() {
        val headings = listOf("Title", "サークル", "ISBN", "作品番号", "URL", "価格", "出版社", "作者")
        val fields = headings.mapIndexed { i, label -> CatalogueField(label, i, i + 2) }
        val sheet = RecordSheet(SheetRef("Sheet", "sheet.xml"), 0, 2, fields, false,
            listOf(CatalogueRecord(1, listOf("My title", "", "", "", "", "¥400", "", ""))))
        val values = sheet.initialValues("Other title", "Artist", "Circle", "https://example.org", "RJ123456", "¥500", "Pub")
        assertEquals("RJ123456", values[5])
        assertNull(values[4])
        val saved = WorkbookRecordUi(StagedWorkbook(File("ignored"), "Books.xlsx", 1, "abc"), "copy",
            listOf(sheet), initialValues = mapOf(0 to values), cover = null).chooseRow(1)
        assertEquals(mapOf(3 to "Circle", 5 to "RJ123456", 6 to "https://example.org", 8 to "Pub", 9 to "Artist"), saved.suggestions)
        assertEquals("My title", saved.values[2])
        assertEquals("¥400", saved.values[7])
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import com.bookcovermatcher.WorkbookRecordUi
import com.bookcovermatcher.core.excel.RecordIssue
import com.bookcovermatcher.core.excel.RecordSheet
import com.bookcovermatcher.core.excel.comments.*
import com.bookcovermatcher.core.remote.AccessToken
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloudRecordSyncTest {
    @get:Rule val temp = TemporaryFolder()
    private val token = AccessToken.of("synthetic")
    private val library by lazy { WorkbookLibrary(temp.newFolder()) }
    private val revised by lazy { temp.newFile("record.tmp").apply { writeBytes("PK\u0003\u0004new".toByteArray()) } }

    private fun original(origin: WorkbookOrigin): SavedWorkbook {
        val added = library.saveRecordCopy("PK\u0003\u0004old".byteInputStream(), "Books.xlsx") as ImportResult.Added
        val account = if (origin == WorkbookOrigin.ONEDRIVE) "microsoft:account" else SelectedDriveFile.GRANT_KEY
        return library.setRemote(added.workbook.id, RemoteOrigin("abc", accountKey = account), origin)!!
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

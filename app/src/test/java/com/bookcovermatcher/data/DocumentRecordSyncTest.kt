// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import com.bookcovermatcher.core.TestWorkbooks
import com.bookcovermatcher.core.excel.RecordIssue
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Synthetic Android Files provider. The document's reported size and timestamp never change. */
class DocumentRecordSyncTest {
    @get:Rule val temp = TemporaryFolder()
    private val before = workbook("Before")
    private val after = workbook("Edited")
    private val dir by lazy { temp.newFolder() }
    private val library by lazy { WorkbookLibrary(dir) }
    private val link = LocalOrigin("content://example/document/123", "Files / Books.xlsx", true)
    private val source by lazy {
        val added = library.import(before.inputStream(), "Books.xlsx") as ImportResult.Added
        library.setLocal(added.workbook.id, link)!!
    }
    private val output by lazy { temp.newFile().apply { writeBytes(after) } }
    private var version: DocumentVersion? = DocumentVersion("123", "Books.xlsx", "application/octet-stream", 100, 123)
    private var bytes = before
    private var reads = 0
    private var writes = 0
    private var closed = false
    private var failClose = false
    private var staleReadback = false
    private var onRead: () -> Unit = {}
    private val docs = object : RecordDocuments {
        override fun writable(uri: String): DocumentVersion? {
            assertEquals(link.uri, uri)
            return version
        }
        override fun read(uri: String): InputStream {
            assertEquals(link.uri, uri)
            reads++
            if (reads > 1) assertTrue("must close before opening a fresh read", closed)
            onRead()
            return (if (staleReadback) before else bytes).inputStream()
        }
        override fun overwrite(uri: String): OutputStream {
            assertEquals(link.uri, uri)
            writes++
            return object : ByteArrayOutputStream() {
                override fun close() {
                    closed = true
                    if (failClose) throw IOException("provider secret")
                    bytes = toByteArray()
                }
            }
        }
    }
    private val sync by lazy { DocumentRecordSync(library, docs) }

    private fun workbook(sheet: String) = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            mapOf(
                "[Content_Types].xml" to "<Types/>",
                "xl/workbook.xml" to TestWorkbooks.workbook(sheet to 1),
                "xl/_rels/workbook.xml.rels" to TestWorkbooks.workbookRels(1),
                "xl/worksheets/sheet1.xml" to "<worksheet/>",
            ).forEach { (name, body) ->
                zip.putNextEntry(ZipEntry(name).apply { time = 0L })
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private suspend fun rejected(): String = try {
        sync.update(source, output)
        throw AssertionError("Unexpected writeback success")
    } catch (e: RecordIssue) { e.message.orEmpty() }

    @Test fun verifiedDocumentUpdateRetainsIdentityAndRefreshesTheLocalCopy() = runBlocking {
        assertTrue(sync.supported(source))
        library.setPinned(source.id, true)
        library.setSummary(source.id, 1, 2, 3)
        val saved = sync.update(source, output)
        assertEquals(1, writes)
        assertEquals(2, reads)
        assertEquals(source.id, saved.id)
        assertTrue(saved.pinned)
        assertNull(saved.sheetCount)
        assertEquals(link, saved.local)
        assertNull(saved.remote)
        assertNotEquals(source.sha256, saved.sha256)
        assertEquals(listOf(saved), WorkbookLibrary(dir).list())
        assertArrayEquals(after, bytes)
        assertArrayEquals(after, library.fileOf(saved).readBytes())
    }

    @Test fun missingGrantUnsupportedDocumentAndChangedFilePreventWrites() = runBlocking {
        assertFalse(sync.supported(source.copy(local = link.copy(retained = false))))
        assertFalse(sync.supported(source.copy(origin = WorkbookOrigin.GOOGLE_DRIVE)))
        assertFalse(sync.supported(source.copy(remote = RemoteOrigin("abc"))))
        val initial = version!!
        version = null
        assertFalse(sync.supported(source))
        rejected()
        version = initial.copy(name = "Wrong.xlsm")
        rejected()
        version = initial
        bytes = before.clone().apply { this[lastIndex]++ }
        rejected()
        assertEquals(0, writes)
        assertEquals(1, reads)
        assertEquals(listOf(source), library.list())
        assertArrayEquals(before, library.fileOf(source).readBytes())
    }

    @Test fun relinkDuringVerificationCannotSwitchTheDestination() = runBlocking {
        val alternate = link.copy(uri = "content://example/document/456")
        onRead = { library.setLocal(source.id, alternate) }
        rejected()
        assertEquals(0, writes)
        assertEquals(alternate, library.byId(source.id)?.local)
    }

    @Test fun grantOrMetadataChangeAfterHashPreventsTruncation() = runBlocking {
        onRead = { version = version?.copy(modified = 456L) }
        rejected()
        assertEquals(0, writes)
        assertArrayEquals(before, bytes)
    }

    @Test fun failedCloseKeepsBothCopiesAndNeverRetries() = runBlocking {
        failClose = true
        val message = rejected()
        assertFalse(message.contains("secret"))
        assertTrue(message.contains("Recovered revision"))
        verifyRecovery()
    }

    @Test fun staleReadbackNeverClaimsSuccessAndKeepsBothCopies() = runBlocking {
        staleReadback = true
        val issue = try {
            sync.update(source, output)
            throw AssertionError("Expected an uncertain provider update")
        } catch (e: RecordRecovery) { e }
        assertEquals(library.list().single { it.id != source.id }.id, issue.recoveryId)
        assertEquals(2, reads)
        verifyRecovery()
    }

    @Test fun changedTemporaryBytesAfterWriteCannotReplaceTheSavedCopy() = runBlocking {
        onRead = { if (reads == 2) output.writeBytes(workbook("Unreviewed")) }
        val issue = try {
            sync.update(source, output)
            throw AssertionError("A different revision must not be installed")
        } catch (e: RecordRecovery) { e }
        assertEquals(1, writes)
        assertArrayEquals(after, bytes)
        assertNull(issue.recoveryId)
        assertEquals(listOf(source), library.list())
        assertArrayEquals(before, library.fileOf(source).readBytes())
    }

    @Test fun anOverlappingUpdateCannotQueueBehindAnUnverifiedWrite() = runBlocking {
        val reading = CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        onRead = {
            if (reads == 1) {
                reading.complete(Unit)
                assertTrue(release.await(5, java.util.concurrent.TimeUnit.SECONDS))
            }
        }
        staleReadback = true
        val first = async(Dispatchers.IO) { rejected() }
        try {
            withTimeout(3000) { reading.await() }
            assertTrue(withTimeout(1000) { rejected() }.contains("already in progress"))
        } finally { release.countDown() }
        assertTrue(first.await().contains("Recovered revision"))
        verifyRecovery()
    }

    private fun verifyRecovery() {
        assertEquals(1, writes)
        val restored = WorkbookLibrary(dir)
        assertEquals(source, restored.byId(source.id))
        assertArrayEquals(before, restored.fileOf(source).readBytes())
        val copy = restored.list().single { it.id != source.id }
        assertNull(copy.local)
        assertNull(copy.remote)
        assertArrayEquals(after, restored.fileOf(copy).readBytes())
    }

    @Test fun identicalBytesDoNotRebindADifferentDocumentOrCopy() {
        val first = source
        val other = link.copy(uri = "content://example/document/999")
        val added = library.importDocument(before.inputStream(), "Books.xlsx", other) as ImportResult.Added
        assertNotEquals(first.id, added.workbook.id)
        assertEquals(link, library.byId(first.id)?.local)
        assertEquals(other, added.workbook.local)
        val repeat = library.importDocument(before.inputStream(), "Books.xlsx", other) as ImportResult.AlreadySaved
        assertEquals(added.workbook.id, repeat.workbook.id)
        assertTrue(library.replaceDocument(first.copy(local = other), output) is ReplaceResult.Rejected)
    }
}

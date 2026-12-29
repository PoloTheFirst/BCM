// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import com.bookcovermatcher.core.secret.AesGcmSecretBox
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class LensReturnStoreTest {
    private val dir = Files.createTempDirectory("lens-return").toFile()
    private val books = File(dir, "books")
    private val library = WorkbookLibrary(books)
    private val bytes = byteArrayOf(80, 75, 3, 4, 5, 6)
    private val image = "synthetic-private-cover-data".toByteArray()
    private val key = AesGcmSecretBox.newKey()
    private var boot = 7
    private var elapsed = 4000L
    private fun store() = LensReturnStore(dir, { boot }, { elapsed }, { key })
    private fun document(id: Int) = (library.importDocument(bytes.inputStream(), "Same.xlsx",
        LocalOrigin("content://fixture/document/$id", "Files", true)) as ImportResult.Added).workbook

    @After fun cleanup() { dir.deleteRecursively() }

    @Test fun coldReturnUsesOnlyTheSelectedIdenticalDocumentAndCanRunJustOnce() = runBlocking {
        val first = document(1)
        val selected = document(2)
        assertNotEquals(first.id, selected.id)
        assertTrue(store().save(image, selected))
        val raw = dir.listFiles()!!.single { it.isFile }.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(raw.contains(image.decodeToString()))
        assertFalse(raw.contains(selected.id))
        assertFalse(raw.contains(selected.local!!.uri))
        elapsed += 6 * 60_000L
        val recovered = store().take(WorkbookLibrary(books))!!
        assertArrayEquals(image, recovered.jpeg)
        assertEquals(selected, recovered.workbook)
        assertNull(store().take(library))
        assertArrayEquals(bytes, library.fileOf(selected).readBytes())
    }

    @Test fun coverAloneNeverChoosesAWorkbookAndClearingInvalidatesIt() = runBlocking {
        document(1)
        assertTrue(store().save(image, null))
        val recovered = store().take(library)!!
        assertArrayEquals(image, recovered.jpeg)
        assertNull(recovered.workbook)
        assertTrue(store().save(image, null))
        store().clear()
        assertNull(store().take(library))
    }

    @Test fun relinkedMissingOrChangedWorkbookInvalidatesBothSelections() = runBlocking {
        val original = document(1)
        assertTrue(store().save(image, original))
        val relinked = library.relinkDocument(original, LocalOrigin("content://fixture/other", "Files", true),
            original.sha256)!!
        assertNull(store().take(library))
        assertTrue(store().save(image, relinked))
        library.fileOf(relinked).writeBytes(bytes.clone().apply { this[lastIndex]++ })
        assertNull(store().take(library))
        assertTrue(store().save(image, relinked))
        assertTrue(library.fileOf(relinked).delete())
        assertNull(store().take(library))
    }

    @Test fun differentCloudAccountOrItemFailsEvenWithTheSameBytes() = runBlocking {
        val file = (library.import(bytes.inputStream(), "Cloud.xlsx") as ImportResult.Added).workbook
        val remote = RemoteOrigin("item", accountKey = "synthetic-account")
        val original = library.setRemote(file.id, remote, WorkbookOrigin.ONEDRIVE)!!
        for (replacement in listOf(remote.copy(itemId = "other"), remote.copy(accountKey = "other"))) {
            assertTrue(store().save(image, original))
            assertNotNull(library.setRemote(file.id, replacement, WorkbookOrigin.ONEDRIVE))
            assertNull(store().take(library))
        }
    }

    @Test fun expirationClockRollbackAndRebootFailClosed() = runBlocking {
        assertTrue(store().save(image, null))
        elapsed += LensReturnStore.TTL_MS
        assertNull(store().take(library))
        assertTrue(store().save(image, null))
        elapsed--
        assertNull(store().take(library))
        assertTrue(store().save(image, null))
        boot++
        assertNull(store().take(library))
        boot = -1
        assertFalse(store().save(image, null))
    }

    @Test fun tamperingKeyLossAndFailedReplacementCannotReplayOldData() = runBlocking {
        assertTrue(store().save(image, null))
        val file = dir.listFiles()!!.single()
        file.writeBytes(file.readBytes().apply { this[lastIndex]++ })
        assertNull(store().take(library))
        assertFalse(file.exists())
        assertTrue(store().save(image, null))
        assertNull(LensReturnStore(dir, { boot }, { elapsed }, { null }).take(library))
        assertTrue(store().save(image, null))
        assertFalse(store().save(byteArrayOf(), null))
        assertNull(store().take(library))
    }
}

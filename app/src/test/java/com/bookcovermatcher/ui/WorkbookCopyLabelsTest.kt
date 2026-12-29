// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import com.bookcovermatcher.data.LocalOrigin
import com.bookcovermatcher.data.RemoteOrigin
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class WorkbookCopyLabelsTest {
    private val imported = LocalDateTime.of(2026, 2, 17, 11, 10, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val base = SavedWorkbook("local", "Sample.xlsm", "Sample.xlsm", "xlsm", "local.xlsm",
        512L, "a".repeat(64), imported, null, false)
    private val picker = base.copy(origin = WorkbookOrigin.GOOGLE_DRIVE,
        remote = RemoteOrigin("opaque-id", accountKey = SelectedDriveFile.GRANT_KEY, syncedAt = imported + 3_000))

    @Test fun checkOrOpenDoesNotChangeTheCopyDate() {
        assertEquals("Imported 2026-02-17 11:10:05 · 512 B", savedCopySummary(base))
        assertEquals("Synced 2026-02-17 11:10:08 · 512 B", savedCopySummary(picker))
        val checked = picker.copy(lastOpenedAt = imported + 4_000,
            remote = picker.remote!!.copy(checkedAt = imported + 5_000))
        assertEquals(savedCopySummary(picker), savedCopySummary(checked))
        assertEquals("512 B", savedCopySummary(base.copy(importedAt = 0)))
    }

    @Test fun matchingVisibleLabelsNeverRelyOnPrivateIds() {
        val other = picker.copy(id = "other", remote = picker.remote!!.copy(itemId = "other-file"))
        assertTrue(hasMatchingCopyLabels(listOf(picker, other)))
        assertFalse(hasMatchingCopyLabels(listOf(picker, other.copy(displayName = "Convention"))))
        assertFalse(hasMatchingCopyLabels(listOf(picker, other.copy(sizeBytes = 900))))
        assertFalse(hasMatchingCopyLabels(listOf(picker, base)))
        val revision = picker.copy(id = "later", remote = picker.remote!!.copy(syncedAt = imported + 5_000))
        assertFalse(hasMatchingCopyLabels(listOf(picker, revision)))
    }

    @Test fun onlyKnownFolderFormatsCanSupplyTheLastFolder() {
        fun graph(path: String) = base.copy(origin = WorkbookOrigin.ONEDRIVE, remote = RemoteOrigin("item", path))
        fun local(location: String) = base.copy(local = LocalOrigin("content://sample/opaque", location, true))
        assertEquals("冬", savedFolderHint(graph("/drive/root:/Events/冬")))
        assertEquals("Winter fair", savedFolderHint(graph("/drives/b!unshown/root:/Events/Winter%20fair")))
        assertEquals("Books", savedFolderHint(local("Internal storage/Documents/Books/Sample.xlsm")))
        assertNull(savedFolderHint(picker.copy(remote = picker.remote!!.copy(path = "/drive/root:/Events"))))
        assertNull(savedFolderHint(local("Document provider / Sample.xlsm (full path unavailable)")))
        assertNull(savedFolderHint(local("Internal storage/Documents/another.xlsm")))
        assertNull(savedFolderHint(local("Internal storage/../Books/Sample.xlsm")))
        for (path in listOf(
            "https://sample.invalid/drive/root:/Books", "/accounts/other/drive/root:/Books",
            "/drive/root:/user@example.invalid", "/drive/root:/https://sample.invalid/Books",
            "/drive/root:/unsafe%2Fvalue", "/drive/root:/abc\u202Edef", "/drive/root:/../../Books",
            "/drive/root:/0123456789abcdef", "/drive/root:/b!private", "/drive/root:/hidden?item=example",
            "/drive/root:/item",
        )) assertNull(path, savedFolderHint(graph(path)))
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import org.junit.Assert.*
import org.junit.Test

class WorkbookLaunchTest {
    private val picker = SavedWorkbook("ab", "Sample.xlsm", "Sample.xlsm", "xlsm", "ab.xlsm",
        1024, "a".repeat(64), 41, null, true, origin = WorkbookOrigin.GOOGLE_DRIVE,
        remote = RemoteOrigin("item", accountKey = SelectedDriveFile.GRANT_KEY))
    private val copy = picker.copy(id = "cd", origin = WorkbookOrigin.LOCAL, fileName = "cd.xlsm",
        remote = null, local = LocalOrigin("content://sample/book", "Files", true))

    @Test fun scanNextRequiresTheSamePostSaveRevisionImportAndDestination() {
        val target = NextRecordSheet(picker, "Summer")
        assertEquals("Summer", target.resolve(picker.copy(displayName = "Renamed")))
        assertNull(target.resolve(null))
        val remote = requireNotNull(picker.remote)
        for (other in listOf(copy, picker.copy(id = "bc"), picker.copy(importedAt = picker.importedAt + 1),
            picker.copy(sha256 = "b".repeat(64)), picker.copy(remote = remote.copy(itemId = "second")),
            picker.copy(remote = remote.copy(accountKey = "changed")))) {
            assertNull(target.resolve(other))
        }
    }

    @Test fun pinsAreHintsAndIdenticalCopiesAreNeverLaunchDefaults() {
        val list = listOf(picker, copy)
        assertNull(list.launchWorkbook(null))
        assertNull(list.shortcut(null))
        assertNull(list.launchWorkbook("Sample.xlsm"))
        assertSame(copy, list.launchWorkbook(copy.launchKey()))
        assertSame(picker, list.shortcut(picker.launchKey()))
        assertSame(picker, listOf(picker, copy.copy(pinned = false)).shortcut(null))
        assertNull(listOf(copy).launchWorkbook(picker.launchKey()))
    }

    @Test fun normalEditsAndRenamesKeepTheBinding() {
        val changed = picker.copy(displayName = "Renamed", sha256 = "b".repeat(64), lastOpenedAt = 950,
            sizeBytes = 2048, pinned = false, remote = picker.remote!!.copy(eTag = "next"))
        assertSame(changed, listOf(changed).launchWorkbook(picker.launchKey()))
    }

    @Test fun changingImportGrantOrAccountRequiresAChoice() {
        val remote = picker.remote!!
        val key = picker.launchKey()
        for (candidate in listOf(picker.copy(importedAt = 42), picker.copy(fileName = "other.xlsm"),
            picker.copy(origin = WorkbookOrigin.ONEDRIVE), picker.copy(remote = remote.copy(accountKey = "wrong")),
            picker.copy(remote = remote.copy(itemId = "other")), picker.copy(local = copy.local))) {
            assertNull(listOf(candidate).launchWorkbook(key))
        }
        assertNotEquals(copy.launchKey(), copy.copy(local = copy.local!!.copy(retained = false)).launchKey())
        assertFalse(key.contains("item") || key.contains("Sample"))
        assertFalse(copy.launchKey().contains("content:"))
    }
}

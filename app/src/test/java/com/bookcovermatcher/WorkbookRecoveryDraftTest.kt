// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher

import com.bookcovermatcher.data.RemoteOrigin
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.StagedWorkbook
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class WorkbookRecoveryDraftTest {
    @Test fun noSecondCloudSubmitAfterAnUnconfirmedCommit() {
        val entry = SavedWorkbook("ab", "Sample.xlsm", "Sample.xlsm", "xlsm", "ab.xlsm",
            1024, "a".repeat(64), 41, null, true, origin = WorkbookOrigin.GOOGLE_DRIVE,
            remote = RemoteOrigin("fixture", accountKey = SelectedDriveFile.GRANT_KEY))
        val before = WorkbookRecordUi(
            source = StagedWorkbook(File(entry.fileName), entry.displayName, entry.sizeBytes, entry.sha256, entry.id),
            copyName = "Revision.xlsm", linked = entry,
            drafts = mapOf(0 to mapOf(1 to "Title", 9 to "Circle")),
            cover = byteArrayOf(1,2,3), progress = "Saving", cloudReview = true, afterSave = AfterSaveAction.PICK_IMAGE,
            expansionAccepted = true, confirmSingleSheet = true, reviewing = true,
        )
        val result = before.afterUnconfirmedUpdate("Review the original.")
        assertNull(result.linked)
        assertNull(result.provider)
        assertFalse(result.cloudReview || result.busy || result.reviewing || result.confirmSingleSheet)
        assertFalse(result.afterSave.continues || result.expansionAccepted)
        assertTrue(result.edited)
        assertEquals(before.values, result.values)
        assertSame(before.cover, result.cover)
        assertSame(before.source, result.source)
        assertEquals("Review the original.", result.recoveryNotice)
    }
}

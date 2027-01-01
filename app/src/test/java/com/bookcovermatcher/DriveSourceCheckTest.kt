// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher

import com.bookcovermatcher.core.remote.RemoteFailure
import com.bookcovermatcher.data.RemoteOrigin
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.SourceObservation
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.googledrive.GoogleDriveImportOutcome
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import com.bookcovermatcher.ui.checkOutcome
import com.bookcovermatcher.ui.pickerError
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException
import org.junit.Assert.*
import org.junit.Test

class DriveSourceCheckTest {
    private val link = RemoteOrigin("item", eTag = "version:1", accountKey = SelectedDriveFile.GRANT_KEY)
    private val entry = SavedWorkbook("a", "Books.xlsm", "Books.xlsm", "xlsm", "a.xlsm",
        1024, "a".repeat(64), 41, null, true, origin = WorkbookOrigin.GOOGLE_DRIVE, remote = link)
    private val target = DrivePickerTarget(entry)
    private val check = DriveSourceCheck(target, epoch = 7, verifiedAt = 50, startedAt = 100)
    private val current = GoogleDriveImportOutcome.Imported(entry.id, entry.displayName, true)

    @Test fun onlyTheActiveRequestAndSourceEpochMayComplete() {
        assertTrue(check.accepts(target, 7))
        assertFalse(check.accepts(target, 8))
        assertFalse(check.accepts(DrivePickerTarget(entry), 7))
        assertEquals(SourceObservation("Checking source…", 100L, lastVerifiedAt = 50L), check.checking)
    }

    @Test fun verificationUsesCompletionTimeAndSurvivesALaterUnsuccessfulAttempt() {
        val saved = listOf(entry.copy(displayName = "Renamed"))
        val success = requireNotNull(check.result(saved, current, 150))
        assertEquals("Up to date with Drive", success.text)
        assertTrue(success.verified)
        assertEquals(150L, success.checkedAt)
        assertEquals(150L, success.lastVerifiedAt)
        val retry = DriveSourceCheck(target, 7, success.lastVerifiedAt, 200)
        assertFalse(retry.checking.verified)
        assertEquals(150L, retry.checking.lastVerifiedAt)
        for ((outcome, message) in listOf(
            pickerError(CancellationException()).checkOutcome() to "Drive check cancelled",
            pickerError(TimeoutException()).checkOutcome() to "Unable to check · timed out",
            GoogleDriveImportOutcome.Failed(RemoteFailure.Offline) to "Unable to check · offline",
            GoogleDriveImportOutcome.Failed(RemoteFailure.PermissionDenied, "private") to "Permission denied",
        )) {
            val result = requireNotNull(retry.result(saved, outcome, 250))
            assertEquals(message, result.text)
            assertFalse(result.verified)
            assertFalse(result.changed)
            assertEquals(250L, result.checkedAt)
            assertEquals(150L, result.lastVerifiedAt)
        }
    }

    @Test fun differentSnapshotMarksTheTappedCopyAsChangedWithoutVerifyingIt() {
        val newer = entry.copy(id = "b", sha256 = "b".repeat(64), remote = link.copy(eTag = "version:2"))
        val other = GoogleDriveImportOutcome.Imported(newer.id, newer.displayName, false)
        val result = requireNotNull(check.result(listOf(newer, entry), other, 150))
        assertTrue(result.changed)
        assertFalse(result.verified)
        assertEquals(50L, result.lastVerifiedAt)
        assertEquals(150L, result.checkedAt)
        assertNull(check.result(listOf(entry), other, 150))
        val unrelated = newer.copy(remote = link.copy(itemId = "other"))
        assertNull(check.result(listOf(entry, unrelated), other, 150))
    }

    @Test fun lateCallbacksCannotLabelAReplacementRelinkOrReimport() {
        assertNull(check.result(emptyList(), current, 150))
        for (replacement in listOf(
            entry.copy(id = "b"),
            entry.copy(importedAt = 99),
            entry.copy(sha256 = "b".repeat(64)),
            entry.copy(remote = link.copy(itemId = "other")),
            entry.copy(remote = link.copy(accountKey = "legacy")),
            entry.copy(remote = link.copy(eTag = "version:2")),
            entry.copy(remote = link.copy(cTag = "other")),
            entry.copy(origin = WorkbookOrigin.LOCAL, remote = null),
        )) {
            assertNull(check.result(listOf(replacement), current, 150))
            assertNull(check.result(listOf(replacement), GoogleDriveImportOutcome.Cancelled, 150))
        }
    }
}

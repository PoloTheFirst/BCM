// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher

import com.bookcovermatcher.core.remote.AccessToken
import com.bookcovermatcher.data.NextRecordSheet
import com.bookcovermatcher.data.RemoteOrigin
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import org.junit.Assert.*
import org.junit.Test

class NextCoverRequestsTest {
    private val saved = SavedWorkbook("f", "Test.xlsm", "Test.xlsm", "xlsm", "f.xlsm",
        1024, "a".repeat(64), 42, null, true, origin = WorkbookOrigin.GOOGLE_DRIVE,
        remote = RemoteOrigin("first", accountKey = SelectedDriveFile.GRANT_KEY))
    private val queue = NextCoverRequests()
    private val photo = AfterSaveAction.PICK_IMAGE
    private val scan = AfterSaveAction.SCAN_COVER

    @Test fun returningToTheRecordDoesNotLaunchAnything() {
        queue.schedule(saved, "Winter", AfterSaveAction.VIEW_RECORD)
        assertNull(queue.pending.value)
        assertNull(queue.sheet)
    }

    @Test fun resumeOrRecreationCannotLaunchOrAcceptTheSameRequestTwice() {
        for (action in listOf(photo, scan)) {
            queue.schedule(saved, "Summer", action)
            val request = requireNotNull(queue.pending.value)
            assertTrue(queue.claim(request, saved))
            assertSame(request, queue.pending.value)
            assertFalse(queue.claim(request, saved))
            assertFalse(queue.finish(null, action, saved))
            assertFalse(queue.finish(request.id, if (action == photo) scan else photo, saved))
            assertTrue(queue.finish(request.id, action, saved))
            assertNull(queue.pending.value)
            assertFalse(queue.finish(request.id, action, saved))
            assertEquals("Summer", queue.sheet?.resolve(saved))
        }
    }

    @Test fun changesBeforeOrDuringThePickerInvalidateTheSession() {
        for (other in listOf(null, saved.copy(id = "g"), saved.copy(sha256 = "b".repeat(64)),
            saved.copy(importedAt = 44), saved.copy(remote = saved.remote!!.copy(itemId = "second")))) {
            queue.schedule(saved, "Winter", photo)
            assertFalse(queue.claim(requireNotNull(queue.pending.value), other))
            assertNull(queue.sheet)
            queue.schedule(saved, "Winter", photo)
            val request = requireNotNull(queue.pending.value)
            assertTrue(queue.claim(request, saved))
            assertFalse(queue.finish(request.id, photo, other))
            assertNull(queue.sheet)
        }
    }

    @Test fun obsoleteResultCannotConsumeANewerRequestEvenOnTheSameSheet() {
        queue.schedule(saved, "Summer", photo)
        val stale = requireNotNull(queue.pending.value)
        assertTrue(queue.claim(stale, saved))
        queue.schedule(saved, "Summer", photo)
        val fresh = requireNotNull(queue.pending.value)
        assertTrue(queue.claim(fresh, saved))
        assertFalse(queue.finish(stale.id, photo, saved))
        assertTrue(queue.finish(fresh.id, photo, saved))
        queue.clear()
        assertNull(queue.sheet)
        assertFalse(NextCoverRequests().finish(fresh.id, photo, saved))
    }

    @Test fun onlyTheSameLiveFollowUpMayReuseWriteAccess() {
        queue.schedule(saved, "Summer", photo)
        val active = requireNotNull(queue.sheet)
        var authorized = true
        val grant = RepeatedAddGrant(active, AccessToken.of("fixture"), { authorized }, 600_000, photo)
        assertTrue(grant.allows(active, saved, "Summer", 599_999))
        assertFalse(grant.allows(null, saved, "Summer", 5))
        assertFalse(grant.allows(NextRecordSheet(saved, "Summer"), saved, "Summer", 5))
        assertFalse(grant.allows(active, saved, "Winter", 5))
        assertFalse(grant.allows(active, saved.copy(sha256 = "b".repeat(64)), "Summer", 5))
        assertFalse(grant.allows(active, saved.copy(importedAt = 43), "Summer", 5))
        assertFalse(grant.allows(active, saved, "Summer", 600_000))
        queue.clear()
        queue.schedule(saved, "Summer", photo)
        assertFalse(grant.allows(queue.sheet, saved, "Summer", 5))
        authorized = false
        assertFalse(grant.allows(active, saved, "Summer", 5))
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.ui

import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveUpdateMessageTest {
    @Test fun cancelledAuthorizationKeepsTheExistingDraftAndDoesNotSuggestSwitchingFiles() {
        val cancelled = pickerError(CancellationException())
        assertTrue(cancelled.messageFor(true).contains("Your draft is still here"))
        assertEquals(cancelled.message, cancelled.messageFor(false))
        val failure = PickerIssue("Check your connection.")
        assertEquals(failure.message, failure.messageFor(true))
    }
}

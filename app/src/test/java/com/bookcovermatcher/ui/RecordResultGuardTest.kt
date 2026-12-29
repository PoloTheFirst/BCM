// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import com.bookcovermatcher.OnlineSearchUi
import com.bookcovermatcher.WorkbookUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordResultGuardTest {
    private var live = OnlineSearchUi(enabled = true, coverRevision = 4)
    private var workbook: WorkbookUi? = null
    private var editorOpen = false
    private val received = mutableListOf<String>()

    private fun action(): ((String) -> Unit)? {
        val selected = workbook
        return guardedRecordAction(live.coverRevision, { live },
            { selected === workbook && !editorOpen },
            if (selected != null) { value: String -> received += value } else null)
    }

    @Test fun lookupCannotFollowADifferentWorkbookWithTheSameName() {
        workbook = WorkbookUi("Sample.xlsm", "1 KB", "first")
        val delayed = requireNotNull(action())
        workbook = WorkbookUi("Sample.xlsm", "1 KB", "second")
        delayed("late result")
        requireNotNull(action())("explicit selection")
        assertEquals(listOf("explicit selection"), received)
    }

    @Test fun aLinkReceivedBeforeChoosingAWorkbookCanStillBeUsed() {
        assertNull(action())
        workbook = WorkbookUi("Sample.xlsm", "1 KB")
        requireNotNull(action())("shared page")
        assertEquals(listOf("shared page"), received)
    }

    @Test fun coverReplacementOrClearingRevokesTheOldAction() {
        workbook = WorkbookUi("Sample.xlsm", "1 KB")
        val delayed = requireNotNull(action())
        live = live.copy(coverRevision = live.coverRevision + 1)
        delayed("old cover")
        requireNotNull(action())("current cover")
        assertEquals(listOf("current cover"), received)
    }

    @Test fun noDeliveryWhileADraftIsOpenOrServicesAreOff() {
        workbook = WorkbookUi("Sample.xlsm", "1 KB")
        val delayed = requireNotNull(action())
        editorOpen = true
        delayed("do not replace draft")
        editorOpen = false
        live = live.copy(enabled = false)
        delayed("revoked search")
        assertEquals(emptyList<String>(), received)
    }
}

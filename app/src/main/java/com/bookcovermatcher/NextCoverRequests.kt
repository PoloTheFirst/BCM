// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher

import com.bookcovermatcher.data.NextRecordSheet
import com.bookcovermatcher.core.remote.AccessToken
import com.bookcovermatcher.data.SavedWorkbook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** A choice on the final review. Copy saves and edits always return to the saved row. */
internal enum class AfterSaveAction {
    VIEW_RECORD, PICK_IMAGE, SCAN_COVER;

    val continues get() = this != VIEW_RECORD
}

/** Only an opaque request ID may be saved across activity recreation. */
internal class NextCoverRequest(val action: AfterSaveAction) {
    val id: String = UUID.randomUUID().toString()
}

/**
 * Main-thread state for a single external result. Keep the sheet after cancellation so a manual
 * retry uses the reviewed tab. Replacing the workbook also invalidates any outstanding result.
 */
internal class NextCoverRequests {
    private val waiting = MutableStateFlow<NextCoverRequest?>(null)
    val pending = waiting.asStateFlow()
    // Keep the same registered callback through rotation until the result is consumed.
    private var launched: NextCoverRequest? = null
    var sheet: NextRecordSheet? = null
        private set

    fun clear() {
        waiting.value = null
        launched = null
        sheet = null
    }

    fun schedule(entry: SavedWorkbook, name: String, action: AfterSaveAction) {
        clear()
        if (!action.continues) return
        sheet = NextRecordSheet(entry, name)
        waiting.value = NextCoverRequest(action)
    }

    fun claim(request: NextCoverRequest, current: SavedWorkbook?): Boolean {
        if (waiting.value !== request || launched != null) return false
        if (sheet?.resolve(current) == null) {
            clear()
            return false
        }
        launched = request
        return true
    }

    fun finish(id: String?, action: AfterSaveAction, current: SavedWorkbook?): Boolean {
        val active = launched ?: return false
        if (active.id != id || active.action != action) return false
        launched = null
        waiting.value = null
        if (sheet?.resolve(current) != null) return true
        clear()
        return false
    }
}

/** Short-lived, never serialized or exposed to the UI. A fresh import or a different
 * continuation for the same bytes cannot reuse a previous authorization. */
internal class RepeatedAddGrant(
    private val binding: NextRecordSheet,
    val token: AccessToken,
    val valid: () -> Boolean,
    val until: Long,
    val action: AfterSaveAction,
) {
    fun allows(active: NextRecordSheet?, source: SavedWorkbook, sheet: String, now: Long): Boolean =
        active === binding && binding.resolve(source) == sheet && now < until && valid()
}

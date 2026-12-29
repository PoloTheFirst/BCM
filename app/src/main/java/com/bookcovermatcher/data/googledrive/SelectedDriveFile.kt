// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data.googledrive

import com.bookcovermatcher.core.remote.RemoteChange
import com.bookcovermatcher.core.remote.RemoteChangeDetector
import com.bookcovermatcher.core.remote.RemoteFailure
import com.bookcovermatcher.core.remote.RemoteItem
import com.bookcovermatcher.core.remote.RemoteResult
import com.bookcovermatcher.core.remote.RemoteState
import com.bookcovermatcher.core.remote.RemoteFileSource
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.WorkbookLibrary
import com.bookcovermatcher.data.WorkbookOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Reads only the chosen Drive file. The caller owns the short-lived drive.file grant. */
class SelectedDriveFile(
    private val source: RemoteFileSource,
    private val session: GoogleDriveSession,
    private val library: WorkbookLibrary,
) {
    companion object {
        /** Grant mode only. Never an account identifier or a credential. */
        const val GRANT_KEY = "picker:file"

        fun isPickerLink(entry: SavedWorkbook): Boolean =
            entry.origin == WorkbookOrigin.GOOGLE_DRIVE && entry.remote?.accountKey == GRANT_KEY
    }

    suspend fun open(fileId: String, previous: SavedWorkbook? = null): GoogleDriveImportOutcome =
        withContext(Dispatchers.IO) {
            if (!GoogleDriveFiles.validId(fileId) ||
                (previous != null && (!isPickerLink(previous) || previous.remote?.itemId != fileId))) {
                return@withContext GoogleDriveImportOutcome.Failed(RemoteFailure.BadRequest)
            }
            val item = when (val result = source.probe(fileId)) {
                is RemoteResult.Err -> return@withContext GoogleDriveImportOutcome.Failed(result.failure)
                is RemoteResult.Ok -> (result.value as? RemoteState.Present)?.item
                    ?: return@withContext GoogleDriveImportOutcome.Failed(RemoteFailure.NotFound)
            }
            ensureActive()
            if (item.id != fileId) return@withContext GoogleDriveImportOutcome.Failed(RemoteFailure.UnexpectedResponse)
            if (item.isFolder || !GoogleDriveFiles.allowedName(item.name))
                return@withContext GoogleDriveImportOutcome.Failed(RemoteFailure.InvalidWorkbook)

            val saved = library.list()
            if (previous != null && saved.none {
                    it.id == previous.id && it.sha256 == previous.sha256 && isPickerLink(it) && it.remote == previous.remote
                }) return@withContext GoogleDriveImportOutcome.Cancelled
            val current = saved.firstOrNull { it.id == previous?.id && isCurrent(it, item) }
                ?: saved.firstOrNull { it.id != previous?.id && isCurrent(it, item) }
            if (current != null) {
                return@withContext GoogleDriveImportOutcome.Imported(current.id, current.displayName, true)
            }

            // Import as a separate snapshot. Session deduplication preserves any existing source.
            session.importItem(item)
        }

    private fun isCurrent(entry: SavedWorkbook, item: RemoteItem): Boolean {
        val remote = entry.remote ?: return false
        if (!isPickerLink(entry) || remote.itemId != item.id) return false
        if (item.sizeBytes != null && item.sizeBytes != entry.sizeBytes) return false
        // GoogleDriveSource maps MD5 (or the version) to eTag. A timestamp alone proves nothing.
        val change = RemoteChangeDetector.compare(remote.eTag, remote.cTag, null, entry.sizeBytes, item)
        if (change != RemoteChange.UNCHANGED) return false
        return library.hasVerifiedCopy(entry)
    }
}

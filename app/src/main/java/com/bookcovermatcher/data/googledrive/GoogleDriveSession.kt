// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.data.googledrive

import com.bookcovermatcher.data.onedrive.SafeWorkbookDownload
import com.bookcovermatcher.data.onedrive.DownloadResult

import kotlinx.coroutines.ensureActive
import com.bookcovermatcher.core.net.ConnectivityMonitor
import com.bookcovermatcher.core.remote.DownloadProgress
import com.bookcovermatcher.core.remote.RemoteFailure
import com.bookcovermatcher.core.remote.RemoteItem
import com.bookcovermatcher.core.remote.RemoteFileSource
import com.bookcovermatcher.data.ImportResult
import com.bookcovermatcher.data.RemoteOrigin
import com.bookcovermatcher.data.WorkbookLibrary
import com.bookcovermatcher.data.WorkbookOrigin

/** What importing one remote workbook produced. */
sealed interface GoogleDriveImportOutcome {
    /**
     * The workbook is in the library. [alreadySaved] is true when identical bytes were already there, so
     * the UI can say "already saved" rather than "saved".
     */
    data class Imported(
        val workbookId: String,
        val displayName: String,
        val alreadySaved: Boolean,
    ) : GoogleDriveImportOutcome

    /** [detail] carries the library's own wording when it rejected the file, if there is one. */
    data class Failed(val failure: RemoteFailure, val detail: String? = null) : GoogleDriveImportOutcome

    data object Cancelled : GoogleDriveImportOutcome
}

/** A Picker transfer validates the selected bytes and saves the file binding in one library write. */
class GoogleDriveSession(
    private val source: RemoteFileSource,
    private val connectivity: ConnectivityMonitor,
    private val library: WorkbookLibrary,
    private val downloader: SafeWorkbookDownload,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun importItem(
        item: RemoteItem,
        onProgress: (DownloadProgress) -> Unit = {},
    ): GoogleDriveImportOutcome {
        if (!GoogleDriveFiles.validId(item.id) || item.isFolder || !GoogleDriveFiles.allowedName(item.name)) {
            return GoogleDriveImportOutcome.Failed(RemoteFailure.BadRequest)
        }
        if (!connectivity.isUsableNow()) return GoogleDriveImportOutcome.Failed(RemoteFailure.Offline)
        return when (val downloaded = downloader.download(item, source, onProgress)) {
            DownloadResult.Cancelled -> GoogleDriveImportOutcome.Cancelled
            is DownloadResult.Failed -> GoogleDriveImportOutcome.Failed(downloaded.failure)
            is DownloadResult.Ready -> try {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                commit(downloaded, item)
            } finally {
                downloaded.file.delete()
            }
        }
    }

    private fun commit(downloaded: DownloadResult.Ready, item: RemoteItem): GoogleDriveImportOutcome {
        val stamp = now()
        val binding = RemoteOrigin(
            item.id, item.path, item.eTag, item.cTag, item.lastModified,
            item.sizeBytes ?: downloaded.sizeBytes, stamp, stamp, SelectedDriveFile.GRANT_KEY, "Google Picker",
        )
        val imported = downloaded.file.inputStream().use { stream ->
            library.importLinked(stream, downloaded.displayName, stamp, WorkbookOrigin.GOOGLE_DRIVE, binding)
        }
        return when (imported) {
            is ImportResult.Added -> GoogleDriveImportOutcome.Imported(
                imported.workbook.id, imported.workbook.displayName, false,
            )
            is ImportResult.AlreadySaved -> GoogleDriveImportOutcome.Imported(
                imported.workbook.id, imported.workbook.displayName, true,
            )
            is ImportResult.Rejected -> GoogleDriveImportOutcome.Failed(RemoteFailure.InvalidWorkbook, imported.message)
        }
    }
}

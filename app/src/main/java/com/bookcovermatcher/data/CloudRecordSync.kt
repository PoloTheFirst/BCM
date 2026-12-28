// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import com.bookcovermatcher.core.excel.RecordIssue
import com.bookcovermatcher.core.remote.AccessToken
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** A target is fixed when the form opens. A display name, digest or document URI alone never authorizes an upload. */
internal fun SavedWorkbook.canUpdateCloud(): Boolean {
    val link = remote ?: return false
    if (local != null || link.itemId.isBlank()) return false
    return when (origin) {
        WorkbookOrigin.GOOGLE_DRIVE -> SelectedDriveFile.isPickerLink(this)
        WorkbookOrigin.ONEDRIVE -> link.accountKey?.startsWith("microsoft:") == true && link.accountKey.length > 10
        WorkbookOrigin.LOCAL -> false
    }
}

internal typealias UploadRecord = suspend (SavedWorkbook, SavedWorkbook, File, AccessToken, () -> Boolean) -> CloudRecordResult

/** Called on IO after the user reviewed a row. Reopen the *same* library id only after verified upload. */
internal class CloudRecordSync(
    private val library: WorkbookLibrary,
    private val upload: UploadRecord = CloudRecordWriter()::write,
) {
    suspend fun update(source: SavedWorkbook, output: File, token: AccessToken, authorized: () -> Boolean): SavedWorkbook {
        val context = currentCoroutineContext()
        fun current(): Boolean {
            context.ensureActive()
            val saved = library.byId(source.id) ?: return false
            return authorized() && source.canUpdateCloud() && saved.origin == source.origin &&
                saved.remote == source.remote && saved.local == source.local && saved.sha256 == source.sha256
        }
        if (!current()) throw RecordIssue("The linked workbook changed. Reopen it before updating.")
        val size = output.length()
        val digest = WorkbookSourceStatus.documentHash(output.inputStream(), size)
            ?: throw RecordIssue("Could not verify the edited workbook.")
        if (source.sha256 == digest) throw RecordIssue("There are no changes to send.")
        val next = source.copy(id = output.name, sizeBytes = size, sha256 = digest, fileName = output.name,
            origin = WorkbookOrigin.LOCAL, remote = null)
        val receipt = when (val result = upload(source, next, output, token, ::current)) {
            is CloudRecordResult.Failed -> throw RecordIssue(result.message)
            is CloudRecordResult.Written -> result.remote
        }
        val error = "Cloud save reported success. Reopen the online workbook before adding another record."
        val link = source.remote ?: throw RecordIssue(error)
        if (receipt.itemId != link.itemId || receipt.accountKey != link.accountKey) throw RecordIssue(error)
        return synchronized(library) {
            if (!current()) throw RecordIssue(error)
            val result = library.replaceFrom(source.id, output, receipt, source.origin)
            (result as? ReplaceResult.Replaced)?.workbook?.takeIf { it.sha256 == digest } ?: throw RecordIssue(error)
        }
    }
}

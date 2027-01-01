// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import com.bookcovermatcher.core.excel.RecordIssue
import com.bookcovermatcher.core.remote.AccessToken
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import com.bookcovermatcher.data.onedrive.WorkbookDownloadValidator
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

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

/**
 * Only for the successful record callback. The writer verified the remote bytes and the sync
 * installed that revision. A later import or an ordinary source check is not a write receipt.
 */
internal fun SavedWorkbook.verifiedRecordObservation(
    current: SavedWorkbook?, signedInMicrosoftKey: String?,
): SourceObservation? {
    val receipt = remote ?: return null
    val checked = receipt.checkedAt ?: return null
    if (!canUpdateCloud() || checked <= 0L || receipt.syncedAt != checked || receipt.sizeBytes != sizeBytes) return null
    if (current == null || current.launchKey() != launchKey() || current.remote != receipt ||
        current.sha256 != sha256 || current.sizeBytes != sizeBytes) return null
    val provider = when (origin) {
        WorkbookOrigin.GOOGLE_DRIVE -> "Drive"
        WorkbookOrigin.ONEDRIVE -> if (signedInMicrosoftKey == receipt.accountKey) "OneDrive" else return null
        WorkbookOrigin.LOCAL -> return null
    }
    return SourceObservation("Up to date with $provider", checked, verified = true)
}

internal typealias UploadRecord = suspend (SavedWorkbook, SavedWorkbook, File, AccessToken, () -> Boolean) -> CloudRecordResult

/** The provider might already have committed. The form must require reopening before another update. */
internal class RecordRecovery(message: String, val recoveryId: String?) : RecordIssue(message)

/** Keep reviewed bytes in app-private storage only. Never relink or overwrite another workbook. */
internal suspend fun recoverRecord(
    library: WorkbookLibrary, source: SavedWorkbook, output: File, size: Long, digest: String,
): RecordRecovery = withContext(NonCancellable) {
    val copy = try {
        val valid = output.isFile && output.length() == size &&
            WorkbookSourceStatus.documentHash(output.inputStream(), size) == digest &&
            WorkbookDownloadValidator.validate(output, "revision.${source.format}") == null
        synchronized(library) {
            val saved = library.list()
            // An unrelated linked item is not a backup. Reuse only an independent verified copy.
            val prior = saved.firstOrNull {
                it.origin == WorkbookOrigin.LOCAL && it.local == null && it.remote == null &&
                    it.format == source.format && it.sizeBytes == size && it.sha256 == digest && library.hasVerifiedCopy(it)
            }
            if (prior != null || !valid) return@synchronized prior
            val names = saved.mapTo(hashSetOf()) { it.displayName.lowercase() }
            val name = generateSequence(1) { it + 1 }.map { number ->
                val suffix = if (number == 1) "" else " $number"
                "Recovered revision$suffix.${source.format}"
            }.first { it.lowercase() !in names }
            val added = output.inputStream().use { library.saveRecordCopy(it, name, expectedSha = digest) } as? ImportResult.Added
            added?.workbook?.takeIf { it.sha256 == digest && it.sizeBytes == size }
        }
    } catch (_: Exception) { null }
    val guidance = if (copy != null) "Your revision is in Saved workbooks as ${copy.displayName}."
        else "Save a separate copy before closing this form."
    RecordRecovery("The original may already have changed. Check it before adding or editing again. $guidance", copy?.id)
}

/** Called on IO after the user reviewed a row. Reopen the *same* library id only after verified upload. */
internal class CloudRecordSync(
    private val library: WorkbookLibrary,
    private val upload: UploadRecord? = null,
) {
    private companion object {
        // Multiple activities can refer to the same cloud file. Never queue a second submission
        // behind one whose result might still be unknown.
        val active = mutableSetOf<Triple<WorkbookOrigin, String?, String>>()
    }

    suspend fun update(source: SavedWorkbook, output: File, token: AccessToken, authorized: () -> Boolean): SavedWorkbook {
        val link = source.remote ?: throw RecordIssue("Reopen the linked workbook before updating.")
        val key = Triple(source.origin, link.accountKey, link.itemId)
        if (!synchronized(active) { active.add(key) })
            throw RecordIssue("An update is already in progress for this workbook. Check the original before trying again.")
        return try {
            commit(source, link, output, token, authorized)
        } finally {
            synchronized(active) { active.remove(key) }
        }
    }

    private suspend fun commit(
        source: SavedWorkbook, link: RemoteOrigin, output: File, token: AccessToken, authorized: () -> Boolean,
    ): SavedWorkbook {
        val context = currentCoroutineContext()
        val key = source.launchKey()
        fun current(): Boolean {
            context.ensureActive()
            val saved = library.byId(source.id) ?: return false
            // A background OneDrive probe may finish while a form is open. Only the
            // check time is incidental. Retain the provider, item, account and revision guards.
            val remote = if (source.origin == WorkbookOrigin.ONEDRIVE)
                saved.remote?.copy(checkedAt = link.checkedAt) else saved.remote
            return authorized() && source.canUpdateCloud() && saved.launchKey() == key &&
                remote == link && saved.local == source.local && saved.sha256 == source.sha256
        }
        if (!current()) throw RecordIssue("The linked workbook changed. Reopen it before updating.")
        val size = output.length()
        val digest = WorkbookSourceStatus.documentHash(output.inputStream(), size)
            ?: throw RecordIssue("Could not verify the edited workbook.")
        if (source.sha256 == digest) throw RecordIssue("There are no changes to send.")
        val next = source.copy(id = output.name, sizeBytes = size, sha256 = digest, fileName = output.name,
            origin = WorkbookOrigin.LOCAL, remote = null)
        var uncertain = false
        try {
            val result = upload?.invoke(source, next, output, token, ::current)
                ?: CloudRecordWriter().writeTracking(source, next, output, token, ::current) { uncertain = it }
            val receipt = when (result) {
                is CloudRecordResult.Failed -> {
                    uncertain = result.mayHaveWritten
                    throw RecordIssue(result.message)
                }
                is CloudRecordResult.Written -> result.remote
            }
            uncertain = true
            check(receipt.itemId == link.itemId && receipt.accountKey == link.accountKey)
            return synchronized(library) {
                check(current())
                val installed = library.replaceFrom(source.id, output, receipt, source.origin, expectedSha = digest)
                check(installed is ReplaceResult.Replaced && installed.workbook.sha256 == digest)
                installed.workbook
            }
        } catch (e: CancellationException) {
            if (uncertain) recoverRecord(library, source, output, size, digest)
            throw e
        } catch (e: Exception) {
            if (uncertain) throw recoverRecord(library, source, output, size, digest)
            throw e
        }
    }
}

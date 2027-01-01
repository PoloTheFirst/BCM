// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import com.bookcovermatcher.core.remote.*
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import java.io.FileNotFoundException
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class SourceObservation(
    val text: String,
    val checkedAt: Long? = null,
    val verified: Boolean = false,
    val path: String? = null,
    val changed: Boolean = false,
    /** A newer unsuccessful attempt must not become the last successful check. */
    val lastVerifiedAt: Long? = checkedAt.takeIf { verified },
)

object WorkbookSourceStatus {
    const val RELINK_DRIVE = "Re-link in Android Files to check Google Drive"

    fun needsDriveRelink(entry: SavedWorkbook): Boolean =
        entry.origin == WorkbookOrigin.GOOGLE_DRIVE && !SelectedDriveFile.isPickerLink(entry)

    /** Graph reports the parent path. A missing path leaves the last known folder in place. */
    internal fun oneDriveAvailable(item: RemoteItem, stamp: Long) =
        SourceObservation("Linked · source available", stamp, verified = true, path = item.path.takeIf { it.isNotBlank() })

    /** Provider size and timestamps can be stale. Compare the actual stream, bounded by the saved size. */
    internal suspend fun documentHash(input: InputStream, expectedBytes: Long): String? = input.use { stream ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = stream.read(buffer)
            if (count < 0) break
            total += count
            if (total > expectedBytes) return null
            digest.update(buffer, 0, count)
        }
        if (total == expectedBytes) digest.digest().joinToString("") { "%02x".format(it) } else null
    }

    /** The automatic check may query availability. Only a deliberate check or Rescan reads content. */
    internal suspend fun checkDocument(
        source: LocalOrigin,
        hasReadGrant: () -> Boolean,
        inspect: suspend () -> SourceObservation,
    ): SourceObservation {
        val result = try {
            if (hasReadGrant()) inspect()
            else if (source.retained) SourceObservation("Original access revoked · re-link")
            else SourceObservation("Original access not retained · re-link")
        } catch (e: CancellationException) { throw e }
        catch (_: SecurityException) { SourceObservation("Original access revoked · re-link") }
        catch (_: FileNotFoundException) { SourceObservation("Original moved or unavailable · re-link") }
        catch (_: Exception) { SourceObservation("Could not check original · try again") }
        val stamp = System.currentTimeMillis()
        return result.copy(checkedAt = stamp, lastVerifiedAt = if (result.verified) stamp else result.lastVerifiedAt)
    }

    internal suspend fun compareDocument(entry: SavedWorkbook, input: InputStream?): SourceObservation {
        if (input == null) return SourceObservation("Could not read original · try again")
        return if (documentHash(input, entry.sizeBytes) == entry.sha256)
            SourceObservation("Up to date with original", verified = true)
        else SourceObservation("Original changed · saved copy kept", changed = true)
    }

    fun failure(failure: RemoteFailure): String = when (failure) {
        RemoteFailure.AuthRequired -> "Sign in to check source"
        RemoteFailure.AuthExpired -> "Session expired"
        RemoteFailure.PermissionDenied -> "Permission denied"
        RemoteFailure.NotFound -> "File unavailable (missing or inaccessible)"
        RemoteFailure.Offline -> "Unable to check · offline"
        RemoteFailure.Timeout -> "Unable to check · timed out"
        is RemoteFailure.Throttled -> "Unable to check · try later"
        else -> "Unable to check · service unavailable"
    }

    fun accountProblem(entry: SavedWorkbook, account: SourceAccount?, signedIn: Boolean): String? {
        if (entry.origin == WorkbookOrigin.LOCAL) return null
        if (entry.remote == null) return "Unlinked"
        if (entry.remote.accountKey == null) return "Account unverified · confirm source account"
        if (!signedIn) return "Sign in to check source"
        if (account == null) return "Account identity unavailable"
        if (entry.remote.accountKey != account.key) return "Different account signed in"
        return null
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import java.io.File
import java.security.MessageDigest

/** A local preference for one import and destination. A rename or normal row update keeps it.
 * A replacement import, a different account or a re-link needs a new explicit selection. */
internal fun SavedWorkbook.launchKey(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    for (field in listOf(id, importedAt.toString(), fileName, origin.name,
        remote?.itemId, remote?.accountKey, local?.uri, local?.retained?.toString())) {
        val bytes = field?.toByteArray(Charsets.UTF_8)
        digest.update((bytes?.size ?: -1).toString().toByteArray(Charsets.US_ASCII))
        digest.update(':'.code.toByte())
        if (bytes != null) digest.update(bytes)
    }
    // The local ID prefix avoids hashing every saved entry on the UI thread.
    return id + "." + digest.digest().joinToString("") { "%02x".format(it) }
}

/** In-memory only. A scan session follows the verified post-save import and revision, never its label. */
internal class NextRecordSheet(entry: SavedWorkbook, private val sheet: String) {
    private val binding = entry.launchKey()
    private val revision = entry.sha256

    fun resolve(current: SavedWorkbook?): String? = sheet.takeIf {
        current != null && current.sha256 == revision && current.launchKey() == binding
    }
}

internal fun List<SavedWorkbook>.launchWorkbook(key: String?): SavedWorkbook? =
    if (key == null) null else {
        val id = key.substringBefore('.')
        singleOrNull { it.id == id && it.launchKey() == key }
    }

/** With no explicit launch choice, a single pin can be offered but never opened automatically. */
internal fun List<SavedWorkbook>.shortcut(key: String?): SavedWorkbook? =
    launchWorkbook(key) ?: singleOrNull { it.pinned }

internal fun SavedWorkbook.sourceLabel(): String = when (origin) {
    WorkbookOrigin.GOOGLE_DRIVE -> if (SelectedDriveFile.isPickerLink(this))
        "Google Drive · Google Picker" else "Google Drive · Re-link needed"
    WorkbookOrigin.ONEDRIVE -> "OneDrive"
    WorkbookOrigin.LOCAL -> if (local == null) "Local copy" else "Android Files"
}

internal suspend fun SavedWorkbook.matchesCopy(file: File): Boolean =
    file.isFile && file.length() == sizeBytes &&
        WorkbookSourceStatus.documentHash(file.inputStream(), sizeBytes) == sha256

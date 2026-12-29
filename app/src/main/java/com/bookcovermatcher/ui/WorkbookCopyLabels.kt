// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import com.bookcovermatcher.core.format.Formatting
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.sourceLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val copyDate = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

/** These describe the saved bytes. Opening a copy or checking its source doesn't make it newer. */
internal fun savedCopySummary(entry: SavedWorkbook): String {
    val size = Formatting.fileSize(entry.sizeBytes)
    val synced = entry.remote?.syncedAt?.takeIf { it > 0 }
    val time = synced ?: entry.importedAt.takeIf { it > 0 } ?: return size
    val date = copyDate.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))
    return if (synced != null) "Synced $date · $size" else "Imported $date · $size"
}

// Graph returns a parent path. Android supplies a full filename for primary storage only.
// Never render provider URLs, account names, volume/drive IDs or unknown location formats.
private val graphRoot = Regex("""^/(?:drive|drives/[a-zA-Z0-9!._-]+)/root:/(.+)$""")
private val folderName = Regex("""[\p{L}\p{M}\p{N} _()・-]{1,64}""")
private val opaqueName = Regex("""(?:[A-Za-z0-9_-]{24,}|[0-9a-fA-F]{16,}|[0-9]{10,})""")

internal fun savedFolderHint(entry: SavedWorkbook): String? {
    val path = when (entry.origin) {
        WorkbookOrigin.GOOGLE_DRIVE -> return null // Picker doesn't supply folders.
        WorkbookOrigin.ONEDRIVE -> {
            val parent = entry.remote?.path ?: return null
            graphRoot.matchEntire(parent)?.groupValues?.get(1)?.replace("%20", " ") ?: return null
        }
        WorkbookOrigin.LOCAL -> {
            val location = entry.local?.location ?: return null
            if (!location.startsWith("Internal storage/") || !location.endsWith("/${entry.originalName}")) return null
            location.removePrefix("Internal storage/").substringBeforeLast('/', "")
        }
    }
    val folders = path.split('/')
    if (folders.any { it.isBlank() || it != it.trim() || !folderName.matches(it) || opaqueName.matches(it) }) return null
    val leaf = folders.last()
    val source = entry.remote
    if (leaf == source?.itemId || leaf == source?.accountKey || leaf == source?.accountLabel) return null
    return leaf
}

/** Only for a hint. The tapped entry retains its complete identity even if all visible labels match. */
internal fun hasMatchingCopyLabels(entries: List<SavedWorkbook>): Boolean =
    entries.groupBy { it.displayName to it.originalName }.values.any { copies ->
        copies.size > 1 && copies.distinctBy {
            Triple(it.sourceLabel(), savedCopySummary(it), savedFolderHint(it))
        }.size < copies.size
    }

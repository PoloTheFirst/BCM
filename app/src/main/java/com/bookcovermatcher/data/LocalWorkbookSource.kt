// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns

/** Original-document provenance only. The saved copy remains independent. Call off the UI thread. */
class LocalWorkbookSource(private val context: Context) {
    private val resolver get() = context.contentResolver

    fun capture(uri: Uri, name: String): LocalOrigin {
        val retained = try {
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (_: SecurityException) {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            hasReadGrant(uri)
        } catch (_: Exception) { false }
        val documentPath = runCatching {
            if (uri.authority == "com.android.externalstorage.documents")
                DocumentsContract.getDocumentId(uri).replaceFirst("primary:", "Internal storage/")
            else null
        }.getOrNull()
        val provider = runCatching {
            context.packageManager.resolveContentProvider(uri.authority ?: "", 0)
                ?.loadLabel(context.packageManager)?.toString()
        }.getOrNull() ?: "Document provider"
        return LocalOrigin(uri.toString(), documentPath ?: "$provider / $name (full path unavailable)", retained)
    }

    private fun hasReadGrant(uri: Uri) = resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }

    suspend fun check(source: LocalOrigin, compareWith: SavedWorkbook? = null): SourceObservation {
        val uri = Uri.parse(source.uri)
        return WorkbookSourceStatus.checkDocument(source, { hasReadGrant(uri) }) {
            if (compareWith != null) {
                WorkbookSourceStatus.compareDocument(compareWith, resolver.openInputStream(uri))
            } else {
                val text = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) "Linked · original available" else "Original moved or unavailable · re-link"
                } ?: "Could not check original · try again"
                SourceObservation(text)
            }
        }
    }

    fun releaseIfUnused(uri: String, entries: List<SavedWorkbook>) {
        if (entries.any { it.local?.uri == uri }) return
        for (mode in listOf(Intent.FLAG_GRANT_WRITE_URI_PERMISSION, Intent.FLAG_GRANT_READ_URI_PERMISSION))
            runCatching { resolver.releasePersistableUriPermission(Uri.parse(uri), mode) }
    }
}

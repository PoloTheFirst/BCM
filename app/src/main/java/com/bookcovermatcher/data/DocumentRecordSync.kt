// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.bookcovermatcher.core.excel.RecordIssue
import com.bookcovermatcher.data.onedrive.WorkbookDownloadValidator
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The provider's size and modification time can help detect a race, never prove equality. */
internal data class DocumentVersion(
    val id: String,
    val name: String,
    val mime: String,
    val size: Long?,
    val modified: Long?,
)

internal interface RecordDocuments {
    /** Return a version only for an exact, persisted read/write grant and a writable document. */
    fun writable(uri: String): DocumentVersion?
    fun read(uri: String): InputStream
    fun overwrite(uri: String): OutputStream
}

private class AndroidRecordDocuments(private val context: Context) : RecordDocuments {
    private val resolver get() = context.contentResolver

    override fun writable(uri: String): DocumentVersion? {
        val target = Uri.parse(uri)
        if (target.scheme != "content" || target.authority.isNullOrBlank() ||
            target.authority.orEmpty().startsWith("${context.packageName}.") ||
            !DocumentsContract.isDocumentUri(context, target)) return null
        if (resolver.persistedUriPermissions.none { it.uri == target && it.isReadPermission && it.isWritePermission })
            return null
        val id = DocumentsContract.getDocumentId(target)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        return resolver.query(target, columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst() || cursor.count != 1) return@use null
            fun text(key: String) = cursor.getString(cursor.getColumnIndexOrThrow(key))
            fun number(key: String) = cursor.getColumnIndex(key).takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong)
            val flags = number(Document.COLUMN_FLAGS)?.toInt() ?: return@use null
            if (flags and Document.FLAG_SUPPORTS_WRITE == 0 ||
                flags and (Document.FLAG_VIRTUAL_DOCUMENT or Document.FLAG_PARTIAL) != 0 ||
                id.isBlank() || text(Document.COLUMN_DOCUMENT_ID) != id) return@use null
            val mime = text(Document.COLUMN_MIME_TYPE) ?: return@use null
            if (mime == Document.MIME_TYPE_DIR || mime.startsWith("application/vnd.google-apps.")) return@use null
            DocumentVersion(id, text(Document.COLUMN_DISPLAY_NAME) ?: return@use null, mime,
                number(Document.COLUMN_SIZE), number(Document.COLUMN_LAST_MODIFIED))
        }
    }

    override fun read(uri: String) = requireNotNull(resolver.openInputStream(Uri.parse(uri)))
    override fun overwrite(uri: String) = requireNotNull(resolver.openOutputStream(Uri.parse(uri), "wt"))
}

/**
 * Write only to the original Android Files URI, on IO. SAF has no conditional PUT. Serialize our own
 * updates, recheck the binding after hashing, and never retry or roll back a provider write.
 */
internal class DocumentRecordSync(
    private val library: WorkbookLibrary,
    private val documents: RecordDocuments,
) {
    constructor(context: Context, library: WorkbookLibrary) : this(library, AndroidRecordDocuments(context.applicationContext))

    private companion object {
        val gate = Mutex()
        const val CHANGED = "The original changed. Save a separate copy before rescanning."
        const val DENIED = "Re-link a writable Excel file in Android Files or save a separate copy."
    }

    private fun version(source: SavedWorkbook): DocumentVersion? {
        val link = source.local ?: return null
        if (source.origin != WorkbookOrigin.LOCAL || source.remote != null || !link.retained ||
            source.format !in WorkbookLibrary.SUPPORTED || !link.uri.startsWith("content://")) return null
        return documents.writable(link.uri)?.takeIf {
            it.name.substringAfterLast('.', "").equals(source.format, ignoreCase = true)
        }
    }

    /** Blocking provider query. Resolve in the same IO pass that opens the record form. */
    fun supported(source: SavedWorkbook): Boolean = try {
        version(source) != null
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { false }

    private fun checkBinding(source: SavedWorkbook) {
        val current = library.byId(source.id)
        if (current == null || current.origin != source.origin || current.remote != null ||
            current.local != source.local || current.sha256 != source.sha256 || current.fileName != source.fileName)
            throw RecordIssue(CHANGED)
    }

    suspend fun update(source: SavedWorkbook, output: File): SavedWorkbook = gate.withLock {
        try {
            val first = version(source) ?: throw RecordIssue(DENIED)
            val uri = requireNotNull(source.local).uri
            checkBinding(source)
            val original = library.fileOf(source)
            if (WorkbookSourceStatus.documentHash(original.inputStream(), source.sizeBytes) != source.sha256)
                throw RecordIssue(CHANGED)
            if (original.canonicalFile == output.canonicalFile ||
                WorkbookDownloadValidator.validate(output, "revision.${source.format}") != null)
                throw RecordIssue("The revised workbook could not be verified.")
            val length = output.length()
            val digest = WorkbookSourceStatus.documentHash(output.inputStream(), length)
                ?: throw RecordIssue("The revised workbook changed. Review the record and try again.")
            if (digest == source.sha256) throw RecordIssue("There are no changes to send.")
            if (WorkbookSourceStatus.documentHash(documents.read(uri), source.sizeBytes) != source.sha256)
                throw RecordIssue(CHANGED)
            if (version(source) != first) throw RecordIssue(CHANGED)
            checkBinding(source)
            currentCoroutineContext().ensureActive()

            // Once truncation may have happened, finish verification even if the screen closes.
            withContext(NonCancellable) {
                try {
                    output.inputStream().use { input ->
                        documents.overwrite(uri).use { sink -> input.copyTo(sink) }
                    }
                    val actual = WorkbookSourceStatus.documentHash(documents.read(uri), length)
                    if (actual != digest) throw RecordIssue(CHANGED)
                    checkBinding(source)
                    val saved = library.replaceDocument(source, output) as? ReplaceResult.Replaced
                    saved?.workbook?.takeIf { it.sha256 == digest && it.id == source.id && it.local == source.local }
                        ?: throw RecordIssue(CHANGED)
                } catch (_: Exception) {
                    throw recovery(source, output)
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: RecordIssue) { throw e }
        catch (_: Exception) { throw RecordIssue("Could not verify the original in Android Files. Re-link it or save a separate copy.") }
    }

    private fun recovery(source: SavedWorkbook, output: File): RecordIssue {
        val copy = runCatching {
            output.inputStream().use { library.saveRecordCopy(it, "Recovered revision.${source.format}") }
        }.getOrNull()
        val guidance = if (copy is ImportResult.Added)
            "Your revision is in Saved workbooks as ${copy.workbook.displayName}."
        else "Save the revision as a separate copy."
        return RecordIssue("Could not confirm the document update. Check the original before retrying. $guidance")
    }
}

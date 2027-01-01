// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher

import android.app.Activity
import android.content.Context
import com.bookcovermatcher.core.remote.AccessToken
import com.bookcovermatcher.core.remote.TokenResult
import com.bookcovermatcher.data.DocumentRecordSync
import com.bookcovermatcher.data.RecordRecovery
import com.bookcovermatcher.data.CloudRecordSync
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.auth.BrowserAuthSessions
import com.bookcovermatcher.data.canUpdateCloud
import com.bookcovermatcher.data.launchKey
import android.net.Uri
import com.bookcovermatcher.core.Config
import com.bookcovermatcher.core.excel.RecordIssue
import com.bookcovermatcher.core.excel.RecordSheet
import com.bookcovermatcher.core.excel.TitleLink
import com.bookcovermatcher.core.excel.comments.SheetCells
import com.bookcovermatcher.core.excel.WorkbookRecordWriter
import com.bookcovermatcher.data.ImportResult
import com.bookcovermatcher.data.NextRecordSheet
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.matchesCopy
import com.bookcovermatcher.data.StagedWorkbook
import com.bookcovermatcher.data.WorkbookLibrary
import com.bookcovermatcher.vision.AndroidImageCodec
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ExistingRecordDraft(
    val original: Map<Int, String>,
    val values: Map<Int, String> = original,
) {
    fun revised(column: Int) = values[column].orEmpty().trim().replace("\r\n", "\n").replace('\r', '\n')
    fun changed(column: Int) = original[column].orEmpty() != revised(column)
}


/** Draft fields and the cover snapshot live in the ViewModel, never in a Bundle or a log. */
internal data class WorkbookRecordUi(
    val source: StagedWorkbook,
    val copyName: String,
    val sheets: List<RecordSheet> = emptyList(),
    val selected: Int = 0,
    val drafts: Map<Int, Map<Int, String>> = emptyMap(),
    val initialValues: Map<Int, Map<Int, String>> = emptyMap(),
    val linked: SavedWorkbook? = null,
    val expansionAccepted: Boolean = false,
    val cloudReview: Boolean = false,
    val afterSave: AfterSaveAction = AfterSaveAction.VIEW_RECORD,
    val confirmSingleSheet: Boolean = false,
    val editRow: Int? = null,
    val rowDrafts: Map<Pair<Int, Int>, ExistingRecordDraft> = emptyMap(),
    val reviewing: Boolean = false,
    val coverEdited: Boolean = false,
    val cover: ByteArray?,
    val progress: String? = "Reading worksheet headings…",
    val error: String? = null,
    val recoveryNotice: String? = null,
    val edited: Boolean = false,
    val sourceLink: TitleLink? = null,
) {
    val sheet get() = sheets.getOrNull(selected)
    val unmappedSourceHost get() = sourceLink?.host?.takeIf { editRow == null && sheet?.hasEditableSource == false }
    val titleLink get() = sourceLink?.takeIf { unmappedSourceHost != null && sheet?.title != null }
    val titleLinkCell: String? get() {
        val target = sheet ?: return null
        val field = target.title ?: return null
        return if (titleLink != null) SheetCells.cellRef(target.row, field.column) else null
    }
    val includedCells: Map<String, String> get() {
        val target = sheet ?: return emptyMap()
        if (editRow != null) return emptyMap()
        return target.includedCells + target.includedCovers.associateWith { "Existing cover note · kept in place" }
    }
    val expansionReady get() = includedCells.isEmpty() || expansionAccepted
    val appendProblem get() = if (editRow == null) sheet?.appendProblem else null
    val activeEdit get() = editRow?.let { rowDrafts[selected to it] }
    val values get() = if (editRow == null) drafts[selected].orEmpty() else activeEdit?.values.orEmpty()
    val provider get() = when (linked?.origin) {
        WorkbookOrigin.GOOGLE_DRIVE -> "Google Drive"
        WorkbookOrigin.ONEDRIVE -> "OneDrive"
        WorkbookOrigin.LOCAL -> "original file"
        else -> null
    }
    val suggestions get() = initialValues[selected].orEmpty().filter { (column, _) ->
        editRow != null && values[column].isNullOrBlank() && activeEdit?.original?.get(column).isNullOrBlank()
    }
    val busy get() = progress != null
    val otherEditedSheets: List<String> get() = buildList {
        for (index in sheets.indices) {
            if (index == selected && editRow == null) continue
            if (drafts[index].orEmpty().filterValues { it.isNotEmpty() } != initialValues[index].orEmpty())
                add(sheets[index].sheet.name)
        }
        if (editRow != null && coverEdited) add("new record cover")
        for ((key, draft) in rowDrafts) {
            val (index, row) = key
            if (index == selected && editRow == row) continue
            if (draft.values.keys.any(draft::changed)) add("${sheets[index].sheet.name} · Row ${row + 1}")
        }
    }

    /** Preserve all input but never retry a potentially committed update from this draft. */
    fun afterUnconfirmedUpdate(message: String) = copy(
        linked = null, progress = null, cloudReview = false, expansionAccepted = false,
        confirmSingleSheet = false, reviewing = false, afterSave = AfterSaveAction.VIEW_RECORD, edited = true,
        error = null, recoveryNotice = message,
    )

    fun chooseRow(row: Int): WorkbookRecordUi {
        val target = sheet ?: throw RecordIssue("This worksheet cannot be edited.")
        val key = selected to row
        val retained = if (key in rowDrafts) rowDrafts
            else rowDrafts + (key to ExistingRecordDraft(target.existingValues(row)))
        return copy(editRow = row, expansionAccepted = false, rowDrafts = retained, afterSave = AfterSaveAction.VIEW_RECORD, reviewing = false, error = null)
    }
}

/** Copy and cloud updates are separate actions. Only a reviewed cloud update can obtain a write grant. */
internal class WorkbookRecordController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val library: WorkbookLibrary,
    private val onUnconfirmed: () -> Unit = {},
    private val continuation: () -> NextRecordSheet? = { null },
    private val onSaved: (SavedWorkbook, RecordSheet, String, AfterSaveAction) -> Unit,
) {
    private val state = MutableStateFlow<WorkbookRecordUi?>(null)
    val ui = state.asStateFlow()

    fun open(
        source: StagedWorkbook,
        format: String,
        selectedSheet: String?,
        photo: ByteArray?,
        title: String?,
        author: String?,
        circle: String?,
        url: String?,
        editRow: Int? = null,
        identifier: String? = null,
        price: String? = null,
        publisher: String? = null,
        isbns: List<String> = emptyList(),
        nextSheet: NextRecordSheet? = null,
    ) {
        if (state.value != null) return
        if (editRow != null || nextSheet == null || nextSheet !== continuation() || photo == null) forgetAccess()
        val initial = WorkbookRecordUi(source, "", cover = photo, editRow = editRow)
        state.value = initial
        scope.launch {
            try {
                val (sheets, name, linked) = withContext(Dispatchers.IO) {
                    val candidate = source.entryId?.let(library::byId)?.takeIf {
                        it.sha256 == source.sha256 && (it.canUpdateCloud() || DocumentRecordSync(context, library).supported(it))
                    }
                    if (nextSheet != null && (candidate == null || nextSheet.resolve(candidate) == null ||
                            library.fileOf(candidate) != source.file || !candidate.matchesCopy(source.file)))
                        throw RecordIssue("The saved workbook changed. Reopen it before adding the next record.")
                    val sheets = WorkbookRecordWriter.inspect(source.file)
                    val ext = if (format.equals("xlsm", true)) "xlsm" else "xlsx"
                    val stem = source.displayName.substringBeforeLast('.').trim()
                        .replace(Regex(""" · copy \d+$"""), "").ifBlank { "Books" }
                    val names = library.list().map { it.displayName }.toSet() + source.displayName
                    Triple(sheets, generateSequence(1) { it + 1 }.map { "$stem · copy $it.$ext" }.first { it !in names }, candidate)
                }
                val drafts = sheets.indices.associateWith {
                    sheets[it].initialValues(title, author, circle, url, identifier, price, publisher, isbns)
                }
                // The viewer's “all sheets” filter is unambiguous only for a single editable sheet.
                val requestedSheet = selectedSheet ?: nextSheet?.resolve(linked)
                val index = if (requestedSheet == null && sheets.size == 1) 0
                    else sheets.indices.singleOrNull { sheets[it].sheet.name == requestedSheet } ?: -1
                if ((requestedSheet != null || nextSheet != null || editRow != null) && index < 0)
                    throw RecordIssue("The selected worksheet cannot be edited. Choose an editable sheet and try again.")
                val draft = initial.copy(
                    copyName = name,
                    linked = linked,
                    afterSave = if (linked != null && index >= 0 && editRow == null && photo != null)
                        reuse(linked, sheets[index].sheet.name)?.action ?: AfterSaveAction.VIEW_RECORD
                    else AfterSaveAction.VIEW_RECORD,
                    sheets = sheets,
                    drafts = drafts,
                    initialValues = drafts,
                    sourceLink = TitleLink.parse(url),
                    selected = if (index >= 0) index else sheets.indexOfFirst {
                        it.bounds != null && it.title != null
                    }.takeIf { it >= 0 } ?: sheets.indexOfFirst { it.title != null }.coerceAtLeast(0),
                    progress = null,
                )
                if (state.value === initial) state.value = if (editRow == null) draft else draft.chooseRow(editRow)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (state.value === initial) failed(initial, e, "Could not read the worksheet. Reopen the workbook and try again.") }
        }
    }

    fun close() {
        if (state.value?.busy != true || state.value?.sheet == null) state.value = null
    }

    private fun edit(retainReview: Boolean = false, change: (WorkbookRecordUi) -> WorkbookRecordUi) {
        val current = state.value?.takeUnless { it.busy } ?: return
        val revised = change(current).copy(error = null)
        // A check and a confirmation only apply to the draft shown at that moment.
        state.value = if (retainReview) revised else revised.copy(
            cloudReview = false, expansionAccepted = false, reviewing = false, confirmSingleSheet = false,
        )
    }

    fun select(index: Int) = edit {
        if (index != it.selected) forgetAccess()
        it.copy(selected = index, expansionAccepted = false, editRow = null, reviewing = false)
    }
    fun selectRow(row: Int) = edit {
        forgetAccess()
        it.chooseRow(row)
    }
    fun change(column: Int, value: String) = edit {
        val updated = it.values + (column to value)
        val row = it.editRow
        if (row == null) it.copy(drafts = it.drafts + (it.selected to updated), edited = true)
        else {
            val draft = requireNotNull(it.activeEdit).copy(values = updated)
            it.copy(rowDrafts = it.rowDrafts + ((it.selected to row) to draft), edited = true, reviewing = false)
        }
    }
    fun removePhoto() = edit { it.copy(cover = null, edited = true, coverEdited = true) }
    fun pickerUnavailable() {
        state.value = state.value?.copy(error = "Photo picker unavailable. You can save without a cover.")
    }

    fun pick(uri: Uri) {
        val current = state.value?.takeUnless { it.busy || it.editRow != null } ?: return
        val cleared = current.copy(cloudReview = false, expansionAccepted = false, confirmSingleSheet = false, reviewing = false)
        state.value = cleared.copy(progress = "Preparing cover…", error = null)
        scope.launch {
            try {
                val jpeg = withContext(Dispatchers.IO) {
                    require(uri.scheme == "content")
                    val bytes = ByteArrayOutputStream()
                    requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val size = input.read(buf)
                            if (size < 0) break
                            if (bytes.size() + size > 16 * 1024 * 1024) throw RecordIssue("Choose a cover under 16 MB.")
                            bytes.write(buf, 0, size)
                        }
                    }
                    val codec = AndroidImageCodec()
                    val image = requireNotNull(codec.decodePhoto(bytes.toByteArray(), Config.MAX_IMAGE_DECODE))
                    codec.encodeJpeg(image, Config.MAX_IMAGE_DECODE)
                }
                state.value = cleared.copy(cover = jpeg, edited = true, coverEdited = true, error = null)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { failed(cleared, e, "Could not read this photo. Choose another one.") }
        }
    }

    fun acceptExpansion(accepted: Boolean) = edit(retainReview = true) {
        if ((it.cloudReview || it.confirmSingleSheet) && it.includedCells.isNotEmpty())
            it.copy(expansionAccepted = accepted) else it
    }

    fun keepEditing() = edit { it.copy(expansionAccepted = false, confirmSingleSheet = false, reviewing = false, cloudReview = false) }

    fun fillEmpty() {
        state.value?.suggestions?.forEach { (column, value) -> change(column, value) }
    }

    fun afterSave(action: AfterSaveAction) = edit(retainReview = true) {
        if (it.linked == null || it.editRow != null || !it.cloudReview) it else it.copy(afterSave = action)
    }

    fun reviewCloud() {
        val current = state.value?.takeUnless { it.busy } ?: return
        val sheet = current.sheet ?: return
        if (current.linked == null) return
        val error = current.appendProblem ?: sheet.validate(current.values) ?: current.activeEdit?.let { draft ->
            if (draft.values.keys.none(draft::changed)) "Change at least one field before saving." else null
        }
        val clean = current.copy(expansionAccepted = false, cloudReview = false, error = error)
        if (error != null) {
            state.value = clean
            return
        }
        val checking = clean.copy(progress = "Checking the proposed changes…")
        state.value = checking
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val saved = library.byId(current.linked.id)
                    if (saved == null || saved.launchKey() != current.linked.launchKey() ||
                        saved.sha256 != current.source.sha256 || library.fileOf(saved) != current.source.file)
                        throw RecordIssue("The saved workbook changed. Reopen it before updating.")
                    WorkbookRecordWriter.preflight(current.source.file, current.source.sha256, sheet,
                        current.editRow, current.values, current.cover, current.titleLink)
                }
                if (state.value === checking) state.value = clean.copy(cloudReview = true)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (state.value === checking) failed(clean, e,
                    "Could not check this workbook. Your draft is still here. No update was sent.")
            }
        }
    }

    private var awaiting: WorkbookRecordUi? = null

    private var grant: RepeatedAddGrant? = null
    private var expiry: kotlinx.coroutines.Job? = null
    fun forgetAccess() {
        grant = null
        expiry?.cancel()
        expiry = null
    }

    private fun reuse(source: SavedWorkbook, sheet: String): RepeatedAddGrant? {
        val active = grant ?: return null
        if (active.allows(continuation(), source, sheet, android.os.SystemClock.elapsedRealtime())) return active
        forgetAccess()
        return null
    }

    fun requestUpdate(activity: Activity?, google: (SavedWorkbook) -> Unit) {
        val current = state.value?.takeIf { it.cloudReview && it.expansionReady && it.appendProblem == null && !it.busy } ?: return
        val source = current.linked ?: return
        if (source.origin == WorkbookOrigin.LOCAL) {
            forgetAccess()
            persist(current.copy(cloudReview = false), null, document = true) { true }
            return
        }
        val link = source.remote ?: return
        val pending = current.copy(progress = "Waiting for ${current.provider}…", cloudReview = false)
        state.value = pending
        awaiting = pending
        val retained = if (current.editRow == null) current.sheet?.let { reuse(source, it.sheet.name) } else null
        if (retained != null) {
            authorized(pending, retained.token, retained.until, retained.valid)
            return
        }
        val generation = BrowserAuthSessions.microsoft.generation
        if (source.origin == WorkbookOrigin.GOOGLE_DRIVE) {
            google(source)
        } else scope.launch {
            val grant = try {
                if (activity != null && link.accountKey != null)
                    BrowserAuthSessions.authorizeOneDriveWrite(activity, link.accountKey) else null
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
            if (awaiting !== pending) return@launch
            if (grant is TokenResult.Success && BrowserAuthSessions.microsoft.generation == generation)
                authorized(pending, grant.token) { BrowserAuthSessions.microsoft.generation == generation }
            else authorizationFailed("OneDrive access wasn’t confirmed. Use the original account with write permission.")
        }
    }

    fun googleAuthorized(fileId: String, token: String) {
        val pending = awaiting ?: return
        if (pending.linked?.origin != WorkbookOrigin.GOOGLE_DRIVE || pending.linked.remote?.itemId != fileId) {
            authorizationFailed()
            return
        }
        authorized(pending, AccessToken.of(token)) { true }
    }

    fun authorizationFailed(reason: String? = null) {
        val pending = awaiting ?: return
        awaiting = null
        if (state.value === pending) state.value = pending.copy(progress = null,
            error = reason ?: "Authorization cancelled. Your form is still here.")
    }

    private fun authorized(
        pending: WorkbookRecordUi, token: AccessToken, previousDeadline: Long? = null, valid: () -> Boolean,
    ) {
        if (state.value !== pending || awaiting !== pending) return
        awaiting = null
        // Never extend the original ten-minute window by adding another row.
        val until = if (pending.afterSave.continues && pending.editRow == null)
            previousDeadline ?: (android.os.SystemClock.elapsedRealtime() + 600_000L) else 0L
        forgetAccess()
        persist(pending, token, rememberUntil = until, valid = valid)
    }

    fun save(discardOthers: Boolean = false) {
        val current = state.value?.takeUnless { it.busy } ?: return
        val target = current.sheet ?: return
        (current.appendProblem ?: target.validate(current.values))?.let {
            state.value = current.copy(error = it)
            return
        }
        val row = current.editRow
        if (row != null && !current.reviewing) {
            val draft = current.activeEdit ?: return
            state.value = if (draft.values.keys.none(draft::changed))
                current.copy(error = "Change at least one field before saving.")
            else current.copy(reviewing = true, error = null)
            return
        }
        if (!current.expansionReady || (!discardOthers && current.otherEditedSheets.isNotEmpty())) {
            state.value = current.copy(confirmSingleSheet = true)
            return
        }
        persist(current, null) { false }
    }

    private fun persist(
        current: WorkbookRecordUi, token: AccessToken?, document: Boolean = false,
        rememberUntil: Long = 0L, valid: () -> Boolean,
    ) {
        if (token == null) forgetAccess()
        val row = current.editRow
        val target = current.sheet ?: return
        val progress = if (token == null && !document) "Verifying and saving copy…" else "Checking and updating ${current.provider}…"
        state.value = current.copy(progress = progress, error = null, confirmSingleSheet = false, reviewing = false)
        scope.launch {
            val entry = try {
                withContext(Dispatchers.IO) {
                    val output = File.createTempFile("record-", ".tmp", context.cacheDir)
                    try {
                        if (row == null) {
                            WorkbookRecordWriter.append(current.source.file, current.source.sha256, output, target, current.values,
                                current.cover, includeExisting = current.expansionAccepted, titleLink = current.titleLink)
                        } else {
                            WorkbookRecordWriter.update(current.source.file, current.source.sha256, output, target, row, current.values)
                        }
                        if (document) {
                            DocumentRecordSync(context, library).update(requireNotNull(current.linked), output)
                        } else if (token != null) {
                            CloudRecordSync(library).update(requireNotNull(current.linked), output, token, valid)
                        } else when (val result = output.inputStream().use { library.saveRecordCopy(it, current.copyName) }) {
                            is ImportResult.Added -> result.workbook
                            is ImportResult.AlreadySaved -> throw RecordIssue("Could not create an independent copy.")
                            is ImportResult.Rejected -> throw RecordIssue(result.message)
                        }
                    } finally {
                        output.delete()
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                forgetAccess()
                if (e is RecordRecovery) {
                    state.value = current.afterUnconfirmedUpdate(e.message ?: "Check the original before trying again.")
                    onUnconfirmed()
                    return@launch
                }
                failed(current, e, if (token != null || document) "Could not confirm the update. Check the original before retrying."
                    else "Could not save the copy. Check storage and workbook permissions, then retry.")
                return@launch
            }
            state.value = null
            val query = target.title?.let { current.values[it.column] } ?: current.values.values.first { it.isNotBlank() }
            // A follow-up is possible only after a verified linked append. Never use a draft
            // choice for an edited row, a separate copy or an uncertain transfer.
            val next = current.afterSave.takeIf { row == null && (token != null || document) }
                ?: AfterSaveAction.VIEW_RECORD
            onSaved(entry, if (row == null) target else target.copy(row = row), query.trim().take(120), next)
            // Bind only after the verified new revision was installed by the ViewModel.
            val active = continuation()
            if (next.continues && token != null && active != null && active.resolve(entry) == target.sheet.name) {
                val remaining = rememberUntil - android.os.SystemClock.elapsedRealtime()
                if (remaining > 0 && valid()) {
                    val retained = RepeatedAddGrant(active, token, valid, rememberUntil, next)
                    grant = retained
                    expiry = scope.launch {
                        kotlinx.coroutines.delay(remaining)
                        if (grant === retained) grant = null
                    }
                }
            }
        }
    }

    private fun failed(previous: WorkbookRecordUi, error: Exception, fallback: String) {
        state.value = previous.copy(progress = null, expansionAccepted = false, confirmSingleSheet = false, reviewing = false, error = (error as? RecordIssue)?.message ?: fallback)
    }

    private val exportState = MutableStateFlow<String?>(null)
    val exportStatus = exportState.asStateFlow()

    fun export(id: String, sha256: String, destination: Uri) {
        exportState.value = "Exporting workbook…"
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    require(destination.scheme == "content" && destination.authority != "${context.packageName}.files")
                    val entry = requireNotNull(library.byId(id))
                    require(entry.sha256 == sha256 && entry.local?.uri != destination.toString())
                    library.fileOf(entry).inputStream().use { source ->
                        requireNotNull(context.contentResolver.openOutputStream(destination, "wt")).use { source.copyTo(it) }
                    }
                }
                exportState.value = "Workbook exported."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { exportState.value = "Export failed. Choose another location. Your saved copy is intact." }
        }
    }

    fun clearExportStatus() { exportState.value = null }
}

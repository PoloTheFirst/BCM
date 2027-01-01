// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookcovermatcher.AfterSaveAction
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.UiState
import com.bookcovermatcher.WorkbookRecordController
import com.bookcovermatcher.WorkbookRecordUi
import com.bookcovermatcher.core.excel.comments.CatalogueField
import com.bookcovermatcher.core.excel.comments.CatalogueTable
import com.bookcovermatcher.core.excel.comments.SheetCells

@Composable
internal fun WorkbookRecordEditor(vm: MainViewModel) {
    val controller = vm.records
    val authorize = rememberGooglePicker(vm, forUpdate = true)
    val activity = generateSequence(androidx.compose.ui.platform.LocalContext.current) {
        (it as? android.content.ContextWrapper)?.baseContext
    }.filterIsInstance<android.app.Activity>().firstOrNull()
    val current by controller.ui.collectAsStateWithLifecycle()
    val draft = current ?: return
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    fun close() {
        if (!draft.busy && draft.edited) confirmDiscard = true else controller.close()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) controller.pick(uri)
    }
    Dialog(
        onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Surface(
            Modifier.widthIn(max = 680.dp).fillMaxWidth().fillMaxHeight().imePadding(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            RecordFields(draft, controller, ::close) {
                try {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } catch (_: Exception) {
                    controller.pickerUnavailable()
                }
            }
        }
        if (draft.cloudReview) ReviewCloudRecord(draft, controller) {
            controller.requestUpdate(activity, authorize)
        }
        if (draft.reviewing) ReviewRecordChanges(draft, controller)
        if (draft.confirmSingleSheet) AlertDialog(
            onDismissRequest = controller::keepEditing,
            title = { Text("Review separate copy") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Save row ${(draft.editRow ?: draft.sheet?.row ?: 0) + 1} on ${draft.sheet?.sheet?.name} in ${draft.copyName}.")
                    if (draft.otherEditedSheets.isNotEmpty())
                        Text("Other unsaved changes will be discarded on ${draft.otherEditedSheets.joinToString()}.")
                    ExpansionReview(draft, controller::acceptExpansion)
                }
            },
            confirmButton = {
                TextButton(onClick = { controller.save(discardOthers = true) }, enabled = draft.expansionReady) {
                    Text("Save selected sheet")
                }
            },
            dismissButton = { TextButton(onClick = controller::keepEditing) { Text("Keep editing") } },
        )
        if (confirmDiscard) AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard this record?") },
            text = { Text("Your changes to this form will be lost.") },
            confirmButton = { TextButton(onClick = controller::close) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
        )
    }
}

@Composable
private fun SheetSelector(draft: WorkbookRecordUi, controller: WorkbookRecordController, modifier: Modifier) {
    val sheet = draft.sheet ?: return
    val colors = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        FilledTonalButton(
            onClick = { expanded = true },
            enabled = !draft.busy && draft.sheets.size > 1,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                disabledContainerColor = colors.secondaryContainer,
                disabledContentColor = colors.onSecondaryContainer,
            ),
        ) {
            val suffix = if (draft.sheets.size > 1) "   ▾" else ""
            Text("${sheet.sheet.name}  ·  Row ${sheet.row + 1}$suffix", maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            draft.sheets.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text("${option.sheet.name}  ·  Row ${option.row + 1}") },
                    onClick = { controller.select(index); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun ChooseRecord(draft: WorkbookRecordUi, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    val sheet = draft.sheet ?: return
    var query by remember { mutableStateOf("") }
    val matches = remember(sheet, query) {
        val search = query.trim()
        if (search.isEmpty()) sheet.records else sheet.records.filter { record ->
            record.row + 1 == search.toIntOrNull() || record.values.any { it.contains(search, ignoreCase = true) }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a record") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(sheet.sheet.name, style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                    label = { Text("Search values or row number") }, modifier = Modifier.fillMaxWidth())
                if (matches.isEmpty()) Text("No matching rows.")
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(matches, key = { it.row }) { record ->
                        val title = sheet.title?.let(record::value)?.takeIf { it.isNotEmpty() }
                            ?: record.values.firstOrNull { it.isNotBlank() }.orEmpty()
                        val savedDraft = draft.rowDrafts[draft.selected to record.row]
                        TextButton(onClick = { onSelect(record.row) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Column(Modifier.fillMaxWidth()) {
                                Text("Row ${record.row + 1} · $title", maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (savedDraft != null && savedDraft.values.keys.any(savedDraft::changed))
                                    Text("Unsaved changes", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ReviewRecordChanges(draft: WorkbookRecordUi, controller: WorkbookRecordController) {
    val sheet = draft.sheet ?: return
    val edit = draft.activeEdit ?: return
    val row = draft.editRow ?: return
    val others = draft.otherEditedSheets
    AlertDialog(
        onDismissRequest = controller::keepEditing,
        title = { Text("Review changes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Row ${row + 1} · ${sheet.sheet.name}", style = MaterialTheme.typography.titleMedium)
                Text("Save as ${draft.copyName}. This saves only a local copy.")
                if (others.isNotEmpty()) Text(
                    "Other unsaved changes will be discarded on ${others.joinToString()}.",
                    color = MaterialTheme.colorScheme.error,
                )
                for (field in sheet.fields.filter { edit.changed(it.column) }) {
                    HorizontalDivider()
                    Text("${field.letter}${row + 1} · ${field.label}", style = MaterialTheme.typography.titleSmall)
                    Text("Before  ${edit.original[field.column].orEmpty().ifEmpty { "(empty)" }}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("After  ${edit.revised(field.column).ifEmpty { "(empty)" }}",
                        color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = { TextButton(onClick = { controller.save(discardOthers = true) }) { Text("Save revised copy") } },
        dismissButton = { TextButton(onClick = controller::keepEditing) { Text("Keep editing") } },
    )
}

@Composable
private fun ReviewCheck(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    hint: String? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ExpansionReview(draft: WorkbookRecordUi, onChange: ((Boolean) -> Unit)? = null) {
    val cells = draft.includedCells
    if (cells.isEmpty()) return
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(WorkspaceSpacing.card), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
            Text("Keep existing cells in place", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
            Text("BCM found data below the table. It can add your record on row ${requireNotNull(draft.sheet).row + 1} without moving or replacing these cells.")
            cells.forEach { (address, value) -> Text("$address · $value") }
            Text("Existing links stay attached. Sorting, filters and table formulas can include these rows.")
            if (onChange != null) ReviewCheck("Include these rows in the table", draft.expansionAccepted, onChange)
        }
    }
}

@Composable
private fun UnmappedSource(draft: WorkbookRecordUi) {
    val host = draft.unmappedSourceHost ?: return
    val cell = draft.titleLinkCell
    Column(verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.nestedPanel)) {
        Text("Source · $host", style = MaterialTheme.typography.titleSmall)
        Text(
            if (cell != null) "The title in $cell will open this source in Excel."
            else "This sheet has no editable title or URL column. The source link won’t be saved.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReviewCloudRecord(draft: WorkbookRecordUi, controller: WorkbookRecordController, submit: () -> Unit) {
    Dialog(
        onDismissRequest = controller::keepEditing,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
            WorkbookUpdateReview(draft, controller::keepEditing, controller::acceptExpansion, controller::afterSave, submit)
        }
    }
}

/** Keep the file and worksheet in view while checking long lists of changed or protected cells. */
@Composable
internal fun WorkbookUpdateReview(
    draft: WorkbookRecordUi,
    keepEditing: () -> Unit,
    acceptExpansion: (Boolean) -> Unit,
    afterSave: (AfterSaveAction) -> Unit,
    submit: () -> Unit,
) {
    val file = draft.linked ?: return
    val sheet = draft.sheet ?: return
    val provider = draft.provider ?: return
    val row = (draft.editRow ?: sheet.row) + 1
    val action = if (draft.editRow == null) "Add" else "Edit"
    val rowLabel = "$action row $row · ${sheet.sheet.name}"
    val typography = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    var longName by remember(file.originalName) { mutableStateOf(false) }
    var longRow by remember(rowLabel) { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        // In landscape or at a large font scale, let the actions scroll with the details
        // instead of squeezing the list of changes into an unusable sliver.
        val pinActions = maxHeight >= 380.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val actions: @Composable () -> Unit = {
            HorizontalDivider()
            Column(
                Modifier.fillMaxWidth().padding(horizontal = WorkspaceSpacing.card, vertical = WorkspaceSpacing.content),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
            ) {
                val cells = draft.includedCells
                if (cells.isNotEmpty()) {
                    val scope = cells.keys.singleOrNull() ?: "${cells.size} existing cells"
                    ReviewCheck(
                        "Include these rows in the table", draft.expansionAccepted, acceptExpansion,
                        "$scope · Required to update $provider",
                    )
                }
                WorkspaceActionPair { width ->
                    Button(
                        onClick = submit, enabled = draft.expansionReady && !draft.busy && draft.appendProblem == null,
                        modifier = width, contentPadding = PaddingValues(WorkspaceSpacing.content),
                    ) { Text("Update $provider", textAlign = TextAlign.Center) }
                    OutlinedButton(onClick = keepEditing, modifier = width) {
                        Text("Keep editing", textAlign = TextAlign.Center)
                    }
                }
            }
        }

        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = WorkspaceSpacing.card, vertical = WorkspaceSpacing.content)) {
                Text("Update $provider?", Modifier.semantics { heading() }, style = typography.titleMedium)
                Text(file.originalName, style = typography.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, onTextLayout = { longName = it.hasVisualOverflow })
                Text(rowLabel, color = colors.primary, style = typography.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, onTextLayout = { longRow = it.hasVisualOverflow })
            }
            HorizontalDivider()
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                Column(
                    Modifier.fillMaxWidth().padding(WorkspaceSpacing.card),
                    verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SavedWorkbookIdentity(file, originalInHeading = !longName)
                    }
                    if (longRow) Text(rowLabel)
                    UnmappedSource(draft)
                    Text("BCM will replace the entire linked Excel file, including all sheets, and refresh its saved copy.")
                    if (file.remote == null) Text("Android Files will write to the original. Avoid editing it elsewhere until the provider finishes syncing.")
                    if (file.origin == com.bookcovermatcher.data.WorkbookOrigin.ONEDRIVE) {
                        Text("Microsoft requests read and write access to your files. BCM will update only this workbook.")
                    }
                    if (draft.otherEditedSheets.isNotEmpty()) Text(
                        "Unsaved changes on ${draft.otherEditedSheets.joinToString()} will be discarded.",
                        color = colors.error,
                    )
                    ExpansionReview(draft)
                    val edit = draft.activeEdit
                    if (edit == null && draft.cover != null) Text("Attach cover at ${SheetCells.cellRef(sheet.row, sheet.coverColumn)}")
                    for (field in sheet.fields) {
                        val column = field.column
                        val value = draft.values[column].orEmpty().trim()
                        if (edit?.changed(column) == false || edit == null && value.isEmpty()) continue
                        HorizontalDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.nestedPanel)) {
                            Text("${field.letter}$row · ${field.label}", style = typography.titleSmall)
                            if (edit != null) {
                                Text("Before  ${edit.original[column].orEmpty().ifEmpty { "(empty)" }}", color = colors.onSurfaceVariant)
                                Text("After  ${edit.revised(column).ifEmpty { "(clear cell)" }}", color = colors.primary)
                            } else Text(value, color = colors.primary)
                        }
                    }
                    if (draft.editRow == null) {
                        HorizontalDivider()
                        AfterUpdateChoices(draft.afterSave, file.remote != null, afterSave)
                    }
                }
                if (!pinActions) actions()
            }
            if (pinActions) actions()
        }
    }
}

@Composable
private fun AfterUpdateChoices(selected: AfterSaveAction, remote: Boolean, choose: (AfterSaveAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text("After update", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
        for (action in AfterSaveAction.entries) {
            val label = when (action) {
                AfterSaveAction.VIEW_RECORD -> "View saved row"
                AfterSaveAction.PICK_IMAGE -> "Choose next image"
                AfterSaveAction.SCAN_COVER -> "Scan next cover"
            }
            val active = action == selected
            Surface(
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { role = Role.RadioButton },
                selected = active,
                onClick = { choose(action) },
                shape = MaterialTheme.shapes.medium,
                color = if (active) colors.secondaryContainer else colors.surfaceContainer,
            ) {
                Row(
                    Modifier.padding(horizontal = WorkspaceSpacing.card, vertical = WorkspaceSpacing.nestedPanel),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
                ) {
                    RadioButton(selected = active, onClick = null)
                    Text(label, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
    if (remote && selected != AfterSaveAction.VIEW_RECORD) {
        Text(
            "BCM can reuse access to this workbook for up to 10 minutes.",
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun RecordFields(
    draft: WorkbookRecordUi,
    controller: WorkbookRecordController,
    onClose: () -> Unit,
    onPick: () -> Unit,
) {
    val sheet = draft.sheet
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val row = draft.editRow
    val focus = LocalFocusManager.current
    var choosingRow by rememberSaveable(draft.selected) { mutableStateOf(false) }
    if (choosingRow && sheet != null) ChooseRecord(draft, onDismiss = { choosingRow = false }) {
        controller.selectRow(it)
        choosingRow = false
    }
    val formHeading: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (row == null) "Add record" else "Edit record", Modifier.semantics { heading() }, style = typography.headlineSmall)
                if (row != null && sheet != null) Text(
                    "Row ${row + 1} · ${sheet.sheet.name}", style = typography.titleSmall, color = colors.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onClose, enabled = !draft.busy || sheet == null, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
    }
    val actions: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
            (draft.error ?: draft.appendProblem)?.let {
                Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.error, style = typography.bodyMedium)
            }
            draft.progress?.let {
                Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = typography.bodyMedium)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (sheet != null && !draft.busy && draft.appendProblem == null) {
                if (draft.provider != null) {
                    Button(onClick = { focus.clearFocus(); controller.reviewCloud() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("Review ${draft.provider} update", textAlign = TextAlign.Center)
                    }
                    TextButton(onClick = { focus.clearFocus(); controller.save() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(if (row == null) "Save a separate copy" else "Review a separate copy", textAlign = TextAlign.Center)
                    }
                } else Button(onClick = { focus.clearFocus(); controller.save() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(if (row == null) "Save a copy and open" else "Review changes", textAlign = TextAlign.Center)
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val pinHeading = maxHeight >= 220.dp * scale
        val pinActions = maxHeight >= 400.dp * scale && WindowInsets.ime.getBottom(LocalDensity.current) == 0
        Column(Modifier.fillMaxSize()) {
            if (pinHeading) Box(Modifier.padding(horizontal = WorkspaceSpacing.card)) { formHeading() }
            RecordFieldList(
                draft = draft,
                change = controller::change,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                footer = if (pinActions) null else actions,
            ) {
                if (!pinHeading) formHeading()
                draft.recoveryNotice?.let { message ->
                    Surface(shape = MaterialTheme.shapes.large, color = colors.errorContainer) {
                        Column(Modifier.fillMaxWidth().padding(WorkspaceSpacing.card),
                            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.nestedPanel)) {
                            Text("Check the original", Modifier.semantics { heading() }, style = typography.titleMedium)
                            Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, style = typography.bodyMedium)
                            Text("Reopen the original before sending another update.", style = typography.bodyMedium)
                        }
                    }
                }
                val linked = draft.linked
                if (linked == null) Text(draft.source.displayName, style = typography.titleMedium)
                else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { SavedWorkbookIdentity(linked) }
                if (sheet != null) {
                    WorkspaceActionPair { width ->
                        if (row == null) {
                            SheetSelector(draft, controller, width)
                        } else {
                            FilledTonalButton(modifier = width, onClick = { focus.clearFocus(); choosingRow = true }, enabled = !draft.busy) {
                                Text("Change row")
                            }
                        }
                        if (row != null) {
                            OutlinedButton(modifier = width, onClick = { focus.clearFocus(); controller.select(draft.selected) }, enabled = !draft.busy) {
                                Text("Add record")
                            }
                        } else if (sheet.records.isNotEmpty()) {
                            OutlinedButton(modifier = width, onClick = { focus.clearFocus(); choosingRow = true }, enabled = !draft.busy) {
                                Text("Edit existing")
                            }
                        }
                    }
                    Text(
                        when {
                            row != null -> "Edit plain text or blank cells. The existing cover stays in place."
                            sheet.starter -> "This worksheet is blank. BCM will add the headings below."
                            else -> "Columns come from row ${sheet.header + 1}. Values are saved as text."
                        },
                        style = typography.bodyMedium, color = colors.onSurfaceVariant,
                    )
                    if (row == null) RecordCoverCard(draft, onPick, controller::removePhoto)
                    if (draft.suggestions.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = controller::fillEmpty, enabled = !draft.busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) { Text("Fill empty fields (${draft.suggestions.size})", textAlign = TextAlign.Center) }
                    }
                }
            }
            if (pinActions) Box(Modifier.padding(horizontal = WorkspaceSpacing.card, vertical = WorkspaceSpacing.content)) {
                actions()
            }
        }
    }
}

@Composable
internal fun RecordCoverCard(draft: WorkbookRecordUi, onPick: () -> Unit, onRemove: () -> Unit) {
    val sheet = draft.sheet ?: return
    val gap = WorkspaceSpacing.content
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        FlowRow(
            Modifier.fillMaxWidth().padding(WorkspaceSpacing.card),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            draft.cover?.let { bytes ->
                val image = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                if (image != null) Image(image, "Cover preview", Modifier.size(76.dp, 106.dp), contentScale = ContentScale.Fit)
            }
            Column(
                Modifier.widthIn(min = 180.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)).weight(1f),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                Text(
                    if (draft.cover == null) "Optional cover"
                    else "Cover note at ${SheetCells.cellRef(sheet.row, sheet.coverColumn)}",
                    style = MaterialTheme.typography.titleSmall,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                    OutlinedButton(onClick = onPick, enabled = !draft.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (draft.cover == null) "Choose photo" else "Change photo", textAlign = TextAlign.Center)
                    }
                    if (draft.cover != null) TextButton(onClick = onRemove, enabled = !draft.busy,
                        modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Remove cover", textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** Only column numbers are kept here. The controller owns the complete draft for editing and review. */
@Composable
internal fun RecordFieldList(
    draft: WorkbookRecordUi,
    change: (Int, String) -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
    header: @Composable () -> Unit = {},
) {
    val sheet = draft.sheet
    val row = draft.editRow
    val values = draft.values
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val focus = LocalFocusManager.current
    val gap = WorkspaceSpacing.content
    val listState = key(draft.selected, row) { androidx.compose.foundation.lazy.rememberLazyListState() }
    LaunchedEffect(draft.recoveryNotice) {
        if (draft.recoveryNotice != null) listState.scrollToItem(0)
    }
    val (calculated, fields) = remember(sheet) {
        if (sheet == null) emptyList<CatalogueField>() to emptyList<CatalogueField>()
        else {
            val (formulas, editable) = sheet.fields.partition { it.column in sheet.calculatedColumns }
            val table = CatalogueTable(sheet.sheet.name, sheet.header, editable, emptyList())
            val first = listOfNotNull(sheet.title?.takeIf { it in editable }, table.authorField, table.circleField)
            formulas to (first + editable).distinctBy { it.column }
        }
    }
    // Snapshot blank columns on selection. A live filter would remove the active editor at the first keystroke.
    var snapshot by rememberSaveable(draft.selected, row) { mutableStateOf<IntArray?>(null) }
    val columns = remember(snapshot) { snapshot?.toSet() }
    val title = sheet?.title?.takeIf { it in fields }
    val missing = fields.count { values[it.column].isNullOrBlank() }
    val visible = if (columns == null) fields else fields.filter {
        it == title || it.column in columns || values[it.column].orEmpty().length > 32767
    }
    val invalid = if (draft.error == null) null else when {
        title != null && values[title.column].isNullOrBlank() -> title
        else -> visible.firstOrNull { values[it.column].orEmpty().length > 32767 }
    }
    var focusColumn by remember(draft.selected, row) { mutableStateOf<Int?>(null) }
    LaunchedEffect(draft.error, invalid) {
        // The first lazy item holds all preamble controls. The title can be above the current viewport.
        if (invalid != null) {
            listState.scrollToItem(1 + visible.indexOf(invalid))
            focusColumn = invalid.column
        }
    }

    LazyColumn(
        state = listState, modifier = modifier,
        contentPadding = PaddingValues(horizontal = WorkspaceSpacing.card, vertical = gap),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
                header()
                UnmappedSource(draft)
                if (row == null && fields.any { it.column in draft.initialValues[draft.selected].orEmpty() }) {
                    Text("Check the suggested values and fill in any missing details.",
                        style = typography.bodyMedium, color = colors.primary)
                }
                if (fields.size >= 6) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                        FilterChip(
                            selected = columns == null,
                            onClick = { focus.clearFocus(); snapshot = null },
                            label = { Text("All fields") }, enabled = !draft.busy, modifier = Modifier.heightIn(min = 48.dp),
                        )
                        FilterChip(
                            selected = columns != null,
                            onClick = {
                                focus.clearFocus()
                                snapshot = fields.filter { values[it.column].isNullOrBlank() }.map { it.column }.toIntArray()
                            },
                            label = { Text("Unfilled ($missing)") }, enabled = !draft.busy && missing > 0,
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
        }
        items(visible, key = { "${draft.selected}-$row-${it.column}" }) { field ->
            val required = title == field
            val text = values[field.column].orEmpty()
            val requester = remember { FocusRequester() }
            if (focusColumn == field.column) LaunchedEffect(field.column) {
                requester.requestFocus()
                focusColumn = null
            }
            OutlinedTextField(
                value = text, onValueChange = { change(field.column, it) },
                label = { Text("${field.letter}  ·  ${field.label}" + if (required) " (required)" else "") },
                modifier = Modifier.fillMaxWidth().focusRequester(requester),
                enabled = !draft.busy, maxLines = 5,
                isError = text.length > 32767 || field == invalid,
                shape = MaterialTheme.shapes.medium,
            )
        }
        if (calculated.isNotEmpty()) item {
            Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
                Column(
                    Modifier.fillMaxWidth().padding(WorkspaceSpacing.card),
                    verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.nestedPanel),
                ) {
                    Text("Calculated by Excel", Modifier.semantics { heading() }, style = typography.titleSmall)
                    calculated.forEach { field ->
                        Text("${field.letter}  ·  ${field.label}", style = typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        if (sheet != null) item {
            Text(
                if (draft.linked != null) "A separate copy stays on this device. Only Update changes the linked workbook."
                else "Save a copy creates a local file named ${draft.copyName} in Saved workbooks.",
                style = typography.bodyMedium, color = colors.onSurfaceVariant,
            )
        }
        if (footer != null) item { footer() }
    }
}

@Composable
internal fun WorkbookRecordActions(ui: UiState, vm: MainViewModel) {
    val state = ui.comments
    val entry = ui.savedWorkbooks.firstOrNull { it.id == ui.openWorkbookId && it.sha256 == state.sha256 }
    val status by vm.records.exportStatus.collectAsStateWithLifecycle()
    LaunchedEffect(state.sha256) { vm.records.clearExportStatus() }
    var pickerError by remember(state.sha256) { mutableStateOf(false) }
    val mime = if (entry?.format == "xlsm") "application/vnd.ms-excel.sheet.macroEnabled.12"
        else "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        if (uri != null && entry != null) vm.records.export(entry.id, state.sha256, uri)
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) { WorkspaceActionPair { width ->
        Button(
            onClick = { vm.openRecordEditor() },
            enabled = !state.loading && !ui.libraryBusy && !ui.isBusy && !ui.workbookLoading && ui.remoteUpdate.canRescan,
            modifier = width,
        ) { Text("Add record") }
        if (entry != null) OutlinedButton(
            onClick = {
                pickerError = false
                vm.records.clearExportStatus()
                val name = entry.displayName.takeIf { it.endsWith(".${entry.format}", true) } ?: "${entry.displayName}.${entry.format}"
                try { export.launch(name) } catch (_: Exception) { pickerError = true }
            },
            enabled = !state.loading && ui.remoteUpdate.canRescan,
            modifier = width,
        ) { Text("Export copy") }
    } }
    val message = if (pickerError) "File picker unavailable. Your saved copy is intact." else status
    if (message != null) Text(
        message, Modifier.padding(horizontal = 14.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
    )
}

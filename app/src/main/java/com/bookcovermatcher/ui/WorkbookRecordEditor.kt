// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.UiState
import com.bookcovermatcher.WorkbookRecordController
import com.bookcovermatcher.WorkbookRecordUi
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
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                    Text("Save row ${(draft.editRow ?: draft.sheet?.row ?: 0) + 1} on ${draft.sheet?.sheet?.name} in ${draft.copyName}.")
                    if (draft.otherEditedSheets.isNotEmpty())
                        Text("Other unsaved changes will be discarded on ${draft.otherEditedSheets.joinToString()}.")
                    ExpansionReview(draft, controller)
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
                Text("Save as ${draft.copyName}. Your original workbook stays unchanged.")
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
private fun ExpansionReview(draft: WorkbookRecordUi, controller: WorkbookRecordController) {
    val cells = draft.includedCells
    if (cells.isEmpty()) return
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(WorkspaceSpacing.card), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
            Text("Keep existing cells in place", style = MaterialTheme.typography.titleSmall)
            Text("BCM found data below the table. It can add your record on row ${requireNotNull(draft.sheet).row + 1} without moving or replacing these cells.")
            cells.forEach { (address, value) -> Text("$address · $value") }
            Text("Existing links stay attached. Sorting, filters and table formulas can include these rows.")
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(
                value = draft.expansionAccepted, role = Role.Checkbox, onValueChange = controller::acceptExpansion,
            ), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                Checkbox(checked = draft.expansionAccepted, onCheckedChange = null)
                Text("Include these rows in the table", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ReviewCloudRecord(draft: WorkbookRecordUi, controller: WorkbookRecordController, submit: () -> Unit) {
    val file = draft.linked ?: return
    val link = file.remote
    val sheet = draft.sheet ?: return
    val row = (draft.editRow ?: sheet.row) + 1
    val edit = draft.activeEdit
    val provider = draft.provider ?: return
    val typography = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = controller::keepEditing,
        title = { Text("Update $provider?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(link?.path?.takeIf { it.isNotBlank() } ?: file.local?.location ?: file.originalName, style = typography.titleMedium)
                val action = if (edit == null) "Add" else "Edit"
                Text("$action row $row · ${sheet.sheet.name}", color = colors.primary, style = typography.titleSmall)
                Text("BCM will replace the linked Excel file and refresh its saved copy.")
                if (link == null) Text("Android Files will write to the original. Avoid editing it elsewhere until the provider finishes syncing.")
                if (file.origin == com.bookcovermatcher.data.WorkbookOrigin.ONEDRIVE) {
                    Text("Microsoft requests read and write access to your files. BCM will update only this workbook.")
                }
                if (draft.otherEditedSheets.isNotEmpty()) Text(
                    "Unsaved changes on ${draft.otherEditedSheets.joinToString()} will be discarded.",
                    color = colors.error,
                )
                ExpansionReview(draft, controller)
                if (edit == null && draft.cover != null) Text("Attach cover at ${SheetCells.cellRef(sheet.row, sheet.coverColumn)}")
                for (field in sheet.fields) {
                    val column = field.column
                    val value = draft.values[column].orEmpty().trim()
                    if (edit?.changed(column) == false || edit == null && value.isEmpty()) continue
                    HorizontalDivider()
                    Text("${field.letter}$row · ${field.label}", style = typography.titleSmall)
                    if (edit != null) Text(edit.original[column].orEmpty().ifEmpty { "(empty)" }, color = colors.onSurfaceVariant)
                    Text(value.ifEmpty { "(clear cell)" }, color = colors.primary)
                }
                if (edit == null) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = draft.scanNext, onCheckedChange = controller::scanNext)
                    Column(Modifier.weight(1f)) {
                        Text("Scan next cover")
                        if (link != null) Text("Reuse access to this workbook for up to 10 min.", style = typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = submit, enabled = draft.expansionReady, modifier = Modifier.heightIn(min = 50.dp)) { Text("Update $provider") }
        },
        dismissButton = { TextButton(onClick = controller::keepEditing) { Text("Keep editing") } },
    )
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
    val values = draft.values
    val row = draft.editRow
    val focus = LocalFocusManager.current
    var choosingRow by rememberSaveable(draft.selected) { mutableStateOf(false) }
    if (choosingRow && sheet != null) ChooseRecord(draft, onDismiss = { choosingRow = false }) {
        controller.selectRow(it)
        choosingRow = false
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (row == null) "Add record" else "Edit record", Modifier.semantics { heading() }, style = typography.headlineSmall)
                if (row != null && sheet != null) Text(
                    "Row ${row + 1} · ${sheet.sheet.name}", style = typography.titleSmall, color = colors.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onClose, enabled = !draft.busy || sheet == null) { Text("Cancel") }
        }
        val listState = key(draft.selected, row) { androidx.compose.foundation.lazy.rememberLazyListState() }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
        ) {
            item {
                Text(draft.source.displayName, style = typography.titleMedium)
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
                }
            }
            if (sheet != null) {
                if (row == null) item {
                    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
                        Row(
                            Modifier.fillMaxWidth().padding(WorkspaceSpacing.content),
                            horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            draft.cover?.let { bytes ->
                                val image = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                                if (image != null) Image(
                                    image, "Cover preview", Modifier.size(76.dp, 106.dp), contentScale = ContentScale.Fit,
                                )
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    if (draft.cover == null) "Optional cover"
                                    else "Cover note at ${SheetCells.cellRef(sheet.row, sheet.coverColumn)}",
                                    style = typography.titleSmall,
                                )
                                OutlinedButton(onClick = onPick, enabled = !draft.busy, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text(if (draft.cover == null) "Choose photo" else "Change photo")
                                }
                                if (draft.cover != null) TextButton(onClick = controller::removePhoto, enabled = !draft.busy) {
                                    Text("Remove cover")
                                }
                            }
                        }
                    }
                }
                if (draft.suggestions.isNotEmpty()) item {
                    FilledTonalButton(onClick = controller::fillEmpty, enabled = !draft.busy) {
                        Text("Fill empty fields (${draft.suggestions.size})")
                    }
                }
                // Use the workbook's own aliases and absolute column numbers. Moving an input
                // to the top of the form must never move its value to a different Excel cell.
                val (calculated, editable) = sheet.fields.partition { it.column in sheet.calculatedColumns }
                val table = CatalogueTable(sheet.sheet.name, sheet.header, editable, emptyList())
                val first = listOfNotNull(sheet.title?.takeIf { it in editable }, table.authorField, table.circleField)
                val fields = (first + editable).distinctBy { it.column }
                if (row == null && fields.any { it.column in draft.initialValues[draft.selected].orEmpty() }) item {
                    Text("Check the suggested values and fill in any missing details.",
                        style = typography.bodyMedium, color = colors.primary)
                }
                items(fields, key = { "${draft.selected}-$row-${it.column}" }) { field ->
                    val required = sheet.title == field
                    val text = values[field.column].orEmpty()
                    OutlinedTextField(
                        value = text,
                        onValueChange = { controller.change(field.column, it) },
                        label = { Text("${field.letter}  ·  ${field.label}" + if (required) " (required)" else "") },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !draft.busy,
                        maxLines = 5,
                        isError = text.length > 32767 || (draft.error != null && required && text.isBlank()),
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
                                Text("${field.letter}  ·  ${field.label}",
                                    style = typography.bodyMedium, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
                item {
                    Text(
                        if (draft.linked != null) "A separate copy stays on this device. Only Update changes the linked workbook."
                        else "Saved workbooks will contain a new local copy named ${draft.copyName}. Your original file stays unchanged.",
                        style = typography.bodyMedium, color = colors.onSurfaceVariant,
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            (draft.error ?: draft.appendProblem)?.let {
                Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.error, style = typography.bodyMedium)
            }
            draft.progress?.let {
                Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = typography.bodyMedium)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (sheet != null && !draft.busy && draft.appendProblem == null && draft.provider != null) {
                Button(onClick = { focus.clearFocus(); controller.reviewCloud() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Review ${draft.provider} update")
                }
                TextButton(onClick = { focus.clearFocus(); controller.save() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (row == null) "Save a separate copy" else "Review a separate copy")
                }
            } else if (sheet != null && !draft.busy && draft.appendProblem == null) Button(onClick = { focus.clearFocus(); controller.save() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(if (row == null) "Save a copy and open" else "Review changes")
            }
        }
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

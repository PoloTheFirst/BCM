// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.ToastKind
import com.bookcovermatcher.UiState
import com.bookcovermatcher.core.format.Formatting
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.ui.components.GradientButton
import com.bookcovermatcher.ui.components.ScreenHeading
import com.bookcovermatcher.ui.theme.Palette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saved workbooks: app-managed copies, the display name, pinning/recency, storage and removal.
 *
 * The workbook bytes and the parsed caches are shown separately, because only the caches can be
 * rebuilt — clearing them never touches a saved workbook.
 */
@Composable
fun WorkbookLibraryScreen(ui: UiState, vm: MainViewModel) {
    BackHandler { vm.closeLibrary() }
    val openDrive = rememberDrivePicker(vm)
    val pickWorkbook = rememberLauncherForActivityResult(OpenWorkbookDocument) { uri ->
        if (uri != null) vm.importWorkbook(uri, validateDocument = true)
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().systemBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        ScreenHeading("Saved workbooks")
                        Text(
                            if (ui.libraryBusy) "Copying the workbook…" else "${ui.savedWorkbooks.size} saved",
                            color = Palette.Muted, style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    LibraryAction("Back") { vm.closeLibrary() }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                    Button(
                        onClick = {
                            if (!launchWorkbookDocument { pickWorkbook.launch(it) }) {
                                vm.showToast("Android Files is unavailable. Try Google Picker or OneDrive.", ToastKind.ERR)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !ui.libraryBusy,
                    ) { Text("Import") }
                    WorkspaceActionPair { width ->
                        GradientButton(
                            onClick = vm::openOneDriveBrowser,
                            colors = Palette.NavyGradient, contentColor = Palette.Text,
                            modifier = width, contentPadding = WorkspaceSpacing.nestedPanel,
                            enabled = !ui.libraryBusy && ui.oneDrive.entryEnabled,
                        ) {
                            CloudImportLabel("OneDrive", ui.oneDrive.accountLabel, ui.oneDrive.signedIn,
                                ui.oneDrive.expired, ui.oneDrive.signingIn)
                        }
                        FilledTonalButton(
                            onClick = openDrive, modifier = width, contentPadding = PaddingValues(WorkspaceSpacing.content),
                            enabled = !ui.libraryBusy && !ui.workbookLoading,
                        ) { Text("Google Drive", textAlign = TextAlign.Center) }
                    }
                }
            }
            if (ui.savedWorkbooks.isEmpty()) item {
                Text(
                    "No workbooks saved yet. Import an .xlsx or .xlsm file and the app keeps its own copy, " +
                        "so it keeps working when the original file moves.",
                    color = Palette.Muted, style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (ui.comparison.selection.isNotEmpty()) item {
                FlowRow(
                    modifier = Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.large)
                        .padding(WorkspaceSpacing.card),
                    horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.nestedPanel),
                    verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${ui.comparison.selection.size}/2 selected for comparison", color = MaterialTheme.colorScheme.onPrimaryContainer)
                    LibraryAction("Compare") { vm.runComparison() }
                    LibraryAction("Clear", Palette.Muted) { vm.clearComparisonSelection() }
                }
            }
            items(ui.savedWorkbooks, key = { it.id }) { entry ->
                SavedWorkbookCard(
                    entry = entry,
                    selectedForComparison = ui.comparison.isSelected(entry.id),
                    onOpen = { vm.openSavedWorkbook(entry.id) },
                    onCompare = { vm.toggleComparisonSelection(entry.id) },
                    onRename = { vm.renameSavedWorkbook(entry.id, it) },
                    onPin = { vm.setSavedWorkbookPinned(entry.id, !entry.pinned) },
                    onRemove = { vm.removeSavedWorkbook(entry.id) },
                    sourceDetails = { WorkbookSourceInfo(entry, ui, vm) },
                )
            }
            item { StoragePanel(ui, vm) }
        }

        // The OneDrive import panel (v2.6.0-dev.1 Phase 4). A dialog over this screen, so Back closes it
        // and the library underneath is unchanged.
        OneDriveBrowserDialog(ui, vm)
    }
}

@Composable
internal fun SavedWorkbookCard(
    entry: SavedWorkbook,
    selectedForComparison: Boolean,
    onOpen: () -> Unit,
    onCompare: () -> Unit,
    onRename: (String) -> Unit,
    onPin: () -> Unit,
    onRemove: () -> Unit,
    sourceDetails: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    var renameText by remember(entry.id, entry.displayName) { mutableStateOf<String?>(null) }
    var confirmingRemoval by remember(entry.id, entry.sha256) { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceContainerHigh,
        shape = MaterialTheme.shapes.large,
        border = if (selectedForComparison || entry.pinned) BorderStroke(1.dp, colors.primary) else null,
    ) {
        Column(Modifier.padding(WorkspaceSpacing.card), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SavedWorkbookIdentity(entry)
                Text(
                    entry.lastOpenedAt?.let { "Last opened ${stamp(it)}" } ?: "Never opened in this app",
                    color = colors.onSurfaceVariant, style = typography.bodySmall,
                )
                Text(
                    savedWorkbookCounts(entry) ?: "Counts appear after the first open",
                    color = colors.onSurfaceVariant, style = typography.bodySmall,
                )
            }
            sourceDetails()
            WorkspaceActionPair { width ->
                Button(onClick = onOpen, modifier = width) { Text("Open") }
                FilledTonalButton(onClick = onCompare, modifier = width) {
                    Text(if (selectedForComparison) "Unselect" else "Compare")
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.nestedPanel),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
            ) {
                LibraryAction(if (entry.pinned) "Unpin" else "Pin", onClick = onPin)
                LibraryAction("Rename") { renameText = entry.displayName }
                LibraryAction("Remove", colors.error) { confirmingRemoval = true }
            }
        }
    }

    renameText?.let { name ->
        LibraryDialog(
            title = "Rename workbook",
            confirmLabel = "Rename",
            enabled = name.isNotBlank(),
            onDismiss = { renameText = null },
            onConfirm = { renameText = null; onRename(name) },
        ) {
            Text(savedSourceName(entry), color = colors.primary, style = typography.labelLarge)
            SavedCopyDetails(entry)
            OutlinedTextField(
                value = name, onValueChange = { renameText = it }, singleLine = true,
                label = { Text("Display name") }, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("The original filename stays the same.") },
            )
        }
    }

    if (confirmingRemoval) {
        LibraryDialog(
            title = "Remove from the library?",
            confirmLabel = "Remove saved copy",
            destructive = true,
            onDismiss = { confirmingRemoval = false },
            onConfirm = { confirmingRemoval = false; onRemove() },
        ) {
            SavedWorkbookIdentity(entry)
            Text(
                "BCM will delete this saved copy and its cache. Any changes saved only in this copy will be lost. " +
                    "The original file stays unchanged.",
                style = typography.bodyMedium, color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StoragePanel(ui: UiState, vm: MainViewModel) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Storage", color = Palette.Text, style = MaterialTheme.typography.titleMedium)
        Text("${Formatting.fileSize(ui.libraryBytes)} in saved workbooks", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
        Text("${Formatting.fileSize(ui.cacheBytes)} in parsed caches", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
        LibraryAction("Clear parsed caches") { vm.clearParseCaches() }
        Text(
            "Clearing caches keeps your saved workbooks. BCM rebuilds each cache when you open the workbook.",
            color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun LibraryAction(
    label: String,
    color: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(WorkspaceSpacing.nestedPanel)) {
        Text(label, color = color, textAlign = TextAlign.Center)
    }
}

@Composable
private fun LibraryDialog(
    title: String,
    confirmLabel: String,
    enabled: Boolean = true,
    destructive: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(WorkspaceSpacing.card),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                content()
                WorkspaceActionPair { width ->
                    OutlinedButton(onClick = onDismiss, modifier = width) { Text("Cancel") }
                    Button(
                        onClick = onConfirm, enabled = enabled, modifier = width,
                        colors = if (destructive) ButtonDefaults.buttonColors(
                            containerColor = colors.error, contentColor = colors.onError,
                        ) else ButtonDefaults.buttonColors(),
                    ) {
                        Text(confirmLabel, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

private fun stamp(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))

// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.UiState
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.sourceLabel

/** Reuse the library's order and identity. A Drive file can also have an Android Files link. */
@Composable
fun SavedWorkbookSourceDialog(ui: UiState, vm: MainViewModel) {
    SavedWorkbookChoices(
        entries = ui.savedWorkbooks,
        loading = ui.workbookLoading,
        onUse = vm::chooseSavedCopy,
        onDismiss = { vm.closeSavedWorkbookPicker() },
    )
}

internal fun savedSourceName(entry: SavedWorkbook): String = entry.sourceLabel()

@Composable
internal fun SavedWorkbookChoices(
    entries: List<SavedWorkbook>,
    loading: Boolean,
    onUse: (SavedWorkbook) -> Unit,
    onDismiss: () -> Unit,
) {
    val matchingLabels = remember(entries) { hasMatchingCopyLabels(entries) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(WorkspaceSpacing.card), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                Text("Use a saved workbook", style = MaterialTheme.typography.titleLarge)
                LazyColumn(
                    Modifier.fillMaxWidth().weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
                ) {
                    when {
                        loading -> item { Text("Opening the saved copy…") }
                        entries.isEmpty() -> item {
                            Text("Open an Excel workbook on Home to save it here.")
                        }
                        else -> {
                            item {
                                Text(
                                    if (matchingLabels) "Some copies look alike. Check each copy in Saved workbooks and use Rename to tell them apart."
                                    else "Choose by source. Opening a saved copy leaves the original unchanged and keeps macros off.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            items(entries, key = { it.id }) { entry ->
                                SavedSourceRow(entry) { onUse(entry) }
                            }
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                    Text("Close")
                }
            }
        }
    }
}

@Composable
private fun SavedSourceRow(entry: SavedWorkbook, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
    ) {
        Column(Modifier.padding(WorkspaceSpacing.card), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SavedWorkbookIdentity(entry)
            savedWorkbookCounts(entry)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

/** Display the same source, pin and filenames wherever a saved copy can be chosen or removed. */
@Composable
internal fun SavedWorkbookIdentity(entry: SavedWorkbook, originalInHeading: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.nestedPanel),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(savedSourceName(entry), color = colors.primary, style = typography.labelLarge, fontWeight = FontWeight.SemiBold)
        if (entry.pinned) {
            Surface(shape = MaterialTheme.shapes.small, color = colors.primaryContainer) {
                Text(
                    "Pinned", Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    color = colors.onPrimaryContainer, style = typography.labelMedium, fontWeight = FontWeight.Bold,
                )
            }
        }
    }
    if (!originalInHeading || entry.displayName != entry.originalName) {
        Text(entry.displayName, style = typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
    if (!originalInHeading && entry.originalName != entry.displayName) {
        Text(entry.originalName, style = typography.bodyMedium, color = colors.onSurfaceVariant)
    }
    SavedCopyDetails(entry)
}

@Composable
internal fun SavedCopyDetails(entry: SavedWorkbook) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodySmall
    Text(remember(entry) { savedCopySummary(entry) }, style = style, color = color)
    remember(entry) { savedFolderHint(entry) }?.let { folder ->
        Text("Folder · $folder", style = style, color = color)
    }
}

internal fun savedWorkbookCounts(entry: SavedWorkbook): String? = listOfNotNull(
    entry.sheetCount?.let { "$it " + if (it == 1) "sheet" else "sheets" },
    entry.commentCount?.let { "$it " + if (it == 1) "comment" else "comments" },
    entry.imageCount?.let { "$it " + if (it == 1) "image" else "images" },
).joinToString(" · ").ifEmpty { null }

// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import androidx.core.content.edit
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.UiState
import com.bookcovermatcher.core.online.DistributionEdition
import com.bookcovermatcher.ui.components.CameraGlyph
import com.bookcovermatcher.ui.components.JpegImage
import com.bookcovermatcher.ui.components.Panel

internal enum class Workspace(val title: String, val detail: String) {
    SCAN("Scan desk", "Choose your workbook once, then scan each cover."),
    LIBRARY("Workbook first", "Keep workbook actions in reach across the app."),
    GUIDED("Step by step", "Follow the capture steps and choose a search task."),
}

internal val LocalWorkspace = compositionLocalOf { Workspace.SCAN }
internal val LocalSelectWorkspace = compositionLocalOf<(Workspace) -> Unit> { {} }

@Composable
internal fun WorkspaceProvider(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("bcm_layout", 0) }
    var selected by remember {
        mutableStateOf(Workspace.entries.firstOrNull {
            it.name == prefs.getString("workspace", "")
        } ?: Workspace.SCAN)
    }
    CompositionLocalProvider(LocalWorkspace provides selected, LocalSelectWorkspace provides { layout ->
        prefs.edit { putString("workspace", layout.name) }
        selected = layout
    }, content = content)
}

@Composable
internal fun WorkspacePicker() {
    val selected = LocalWorkspace.current
    val select = LocalSelectWorkspace.current
    var expanded by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 52.dp)) {
        Text("Workspace layout · ${selected.title}", textAlign = TextAlign.Center)
    }
    if (expanded) AlertDialog(
        onDismissRequest = { expanded = false },
        title = { Text("Workspace layout") },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                Workspace.entries.forEach { layout ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(layout == selected, role = Role.RadioButton) {
                        select(layout)
                        expanded = false
                    }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(layout == selected, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(layout.title, style = MaterialTheme.typography.titleMedium)
                            Text(layout.detail, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { expanded = false }) { Text("Close") } },
    )
}

/** Both controls share a row when each label has room, otherwise each gets its own line. */
@Composable
internal fun WorkspaceActionPair(content: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 300.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) {
            Column(verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                content(Modifier.fillMaxWidth().heightIn(min = 52.dp))
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                content(Modifier.weight(1f).heightIn(min = 52.dp))
            }
        }
    }
}

@Composable
internal fun CoverStart(ui: UiState, actions: ScreenActions, discover: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val compact = LocalWorkspace.current == Workspace.LIBRARY
    Surface(shape = MaterialTheme.shapes.extraLarge,
        color = if (compact) colors.surfaceContainerHigh else colors.primaryContainer,
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(WorkspaceSpacing.coverHero), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                val current = ui.target
                if (current != null) {
                    JpegImage(current.thumbJpeg, Modifier.size(86.dp, 114.dp).clip(MaterialTheme.shapes.medium), "Selected cover")
                } else if (!compact) BookInFrame()
                Column(Modifier.widthIn(min = 170.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)).weight(1f)) {
                    Text(if (current == null) "Scan a cover" else "Cover ready",
                        style = MaterialTheme.typography.headlineSmall, fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(if (current == null) "Fit all four corners in the frame or choose a photo."
                        else ui.imageName ?: "Camera scan", style = MaterialTheme.typography.bodyMedium)
                }
            }
            WorkspaceActionPair { width ->
                Button(onClick = actions.onScan, enabled = !ui.isBusy, modifier = width,
                    contentPadding = PaddingValues(WorkspaceSpacing.content)) {
                    CameraGlyph(LocalContentColor.current, size = 20.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(if (ui.target == null) "Camera" else "Rescan")
                }
                FilledTonalButton(onClick = actions.onPickImage, enabled = !ui.isBusy,
                    modifier = width, contentPadding = PaddingValues(WorkspaceSpacing.content)) {
                    Text("Choose image")
                }
            }
        }
    }
    CoverActions(ui, discover)
}

@Composable
internal fun CoverActions(ui: UiState, discover: () -> Unit) {
    val available = ui.online.reverse.providers.isNotEmpty()
    OutlinedButton(onClick = discover, enabled = !ui.isBusy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Icon(Icons.Filled.Search, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(when {
            available && ui.target != null -> "More search options"
            available -> "Find image source"
            DistributionEdition.catalogueEnabled -> "Search catalogues or read text"
            else -> "Read cover text"
        })
    }
}

@Composable
internal fun CoverStrip(ui: UiState, onPickImage: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
        ui.target?.let { JpegImage(it.thumbJpeg, Modifier.size(54.dp, 72.dp).clip(MaterialTheme.shapes.small), "Selected cover") }
        Text(if (ui.target == null) "No cover selected" else ui.imageName ?: "Camera scan",
            modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        TextButton(onClick = onPickImage, enabled = !ui.isBusy) { Text(if (ui.target == null) "Choose image" else "Change image") }
    }
}

/** A bound volume in a capture frame, using only the active palette. */
@Composable
private fun BookInFrame() {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.size(92.dp)) {
        val u = size.width / 100
        val ink = colors.primary
        val center = Offset(50*u,50*u)
        repeat(4) { n ->
            rotate(90f*n, center) {
                drawPath(Path().apply {
                    moveTo(6*u,25*u); lineTo(6*u,14*u); quadraticTo(6*u,6*u,14*u,6*u); lineTo(25*u,6*u)
                }, ink, style = Stroke(width=3*u, cap=StrokeCap.Round))
            }
        }
        rotate(-9f, center) {
            drawRoundRect(colors.onPrimaryContainer, Offset(25*u,16*u), Size(54*u,72*u), CornerRadius(6*u))
            drawRoundRect(colors.surfaceBright, Offset(28*u,20*u), Size(49*u,65*u), CornerRadius(4*u))
            drawRoundRect(ink, Offset(25*u,13*u), Size(54*u,66*u), CornerRadius(5*u))
            drawLine(colors.onPrimary.copy(alpha=.55f), Offset(34*u,14*u), Offset(34*u,78*u), 1.5f*u)
            drawPath(Path().apply {
                moveTo(56*u,27*u); quadraticTo(58*u,43*u,71*u,44*u)
                quadraticTo(58*u,46*u,56*u,61*u); quadraticTo(54*u,46*u,41*u,44*u)
                quadraticTo(54*u,43*u,56*u,27*u)
            }, colors.tertiaryContainer)
            drawLine(colors.onPrimary, Offset(46*u,68*u), Offset(66*u,68*u), 2*u, StrokeCap.Round)
        }
    }
}

/** The workbook layout keeps the active file and add action available on other destinations. */
@Composable
internal fun WorkbookBar(ui: UiState, vm: MainViewModel, actions: ScreenActions) {
    val current = ui.workbook
    val ready = !ui.workbookLoading && !ui.libraryBusy && !ui.isBusy
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
            TextButton(onClick = vm::openSavedWorkbookPicker, enabled = ready, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(current?.name ?: "Saved workbooks", maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            FilledTonalButton(onClick = { if (current == null) actions.onPickWorkbook() else vm.openRecordEditor() },
                enabled = ready, modifier = Modifier.widthIn(max = 146.dp).heightIn(min = 48.dp)) {
                Text(if (current == null) "Choose file" else "Add record")
            }
        }
    }
}

/** Guided mode replaces the results tabs with an explicit task chooser. */
@Composable
internal fun SearchTaskPicker(ui: UiState, vm: MainViewModel) {
    var expanded by remember { mutableStateOf(false) }
    val labels = mapOf(
        com.bookcovermatcher.SearchResultsTab.WORKBOOK to "Compare with workbook",
        com.bookcovermatcher.SearchResultsTab.ONLINE to
            if (DistributionEdition.catalogueEnabled) "Find sources or read text" else "Read cover text",
        com.bookcovermatcher.SearchResultsTab.BOOKMARKS to "Review bookmarks",
    )
    FilledTonalButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(labels.getValue(ui.searchTab), modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text("Change")
    }
    if (expanded) AlertDialog(
        onDismissRequest = { expanded = false },
        title = { Text("Choose a task") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                for ((tab, label) in labels) {
                    Row(Modifier.fillMaxWidth().selectable(tab == ui.searchTab, role = Role.RadioButton) {
                        vm.selectSearchTab(tab)
                        expanded = false
                    }.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(tab == ui.searchTab, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { expanded = false }) { Text("Close") } },
    )
}

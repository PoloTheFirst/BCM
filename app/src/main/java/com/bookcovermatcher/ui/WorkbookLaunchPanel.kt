// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bookcovermatcher.data.SavedWorkbook

@Composable
internal fun WorkbookShortcut(entry: SavedWorkbook, enabled: Boolean, onOpen: (SavedWorkbook) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val workspace = LocalWorkspace.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = when (workspace) {
            Workspace.SCAN -> colors.surfaceContainerHigh
            Workspace.LIBRARY -> colors.surfaceContainer
            Workspace.GUIDED -> colors.secondaryContainer
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(WorkspaceSpacing.card), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Saved copy · not open", style = MaterialTheme.typography.titleSmall)
                SavedWorkbookIdentity(entry)
                when (workspace) {
                    Workspace.LIBRARY -> savedWorkbookCounts(entry)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Workspace.GUIDED -> Text("Check the saved copy, then review the new row before updating the original.",
                        style = MaterialTheme.typography.bodyMedium)
                    Workspace.SCAN -> Unit
                }
            }
            val button = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            if (workspace == Workspace.LIBRARY) {
                OutlinedButton(onClick = { onOpen(entry) }, enabled = enabled, modifier = button) { Text("Open saved copy") }
            } else {
                Button(onClick = { onOpen(entry) }, enabled = enabled, modifier = button) { Text("Open saved copy") }
            }
        }
    }
}

@Composable
internal fun LaunchWorkbookOption(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
        .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
        .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Open on launch", style = MaterialTheme.typography.titleSmall)
            Text("Use this saved copy when BCM starts.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

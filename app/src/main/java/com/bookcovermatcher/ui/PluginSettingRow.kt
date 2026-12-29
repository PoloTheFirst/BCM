// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/** Allow a separate control line when the icon, label, switch and options cannot share a row. */
internal fun stackPluginControls(widthDp: Float, fontScale: Float): Boolean =
    widthDp < 318f || fontScale > 1.22f

/** Grouped rows share a surface. The options button is a sibling of the labelled toggle. */
@Composable
internal fun PluginSettingRow(
    name: String,
    summary: String,
    checked: Boolean,
    enabled: Boolean,
    status: String?,
    onToggle: (Boolean) -> Unit,
    onRemove: (() -> Unit)? = null,
    art: PluginArt = PluginArt.PLUGIN,
    caption: String = summary,
    grouped: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val parent = art == PluginArt.MARKET
    val selection = if (checked) "On" else "Off"
    val state = if (status == null) selection else "$selection, $status"
    val foreground = if (parent) colors.onPrimaryContainer else colors.onSurface
    val supporting = if (parent) foreground else colors.onSurfaceVariant
    var details by rememberSaveable(name) { mutableStateOf(false) }
    if (details) AlertDialog(
        onDismissRequest = { details = false },
        icon = { PluginIllustration(art, Modifier.size(54.dp)) },
        title = { Text(name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(summary)
                Text(state, style = MaterialTheme.typography.labelLarge)
            }
        },
        confirmButton = { TextButton(onClick = { details = false }) { Text("Done") } },
        dismissButton = {
            if (onRemove != null) TextButton(onClick = { details = false; onRemove() }) { Text("Remove plugin…") }
        },
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = if (grouped) androidx.compose.ui.graphics.RectangleShape else MaterialTheme.shapes.large,
        color = when {
            parent -> colors.primaryContainer
            grouped -> Color.Transparent
            else -> colors.surfaceContainerLow
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = stackPluginControls(maxWidth.value, LocalDensity.current.fontScale)
            val toggle = Modifier.toggleable(
                value = checked, enabled = enabled, role = Role.Switch, onValueChange = onToggle,
            ).semantics { stateDescription = state }.heightIn(min = 52.dp)
            val label: @Composable RowScope.() -> Unit = {
                PluginIllustration(art, Modifier.size(if (parent) 50.dp else 44.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(name, style = if (parent) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                        color = foreground)
                    Text(caption, style = MaterialTheme.typography.bodySmall, color = supporting)
                    if (status != null) Text(status, style = MaterialTheme.typography.labelMedium, color = foreground)
                }
            }
            val control = @Composable {
                Switch(checked = checked, onCheckedChange = null, enabled = enabled,
                    thumbContent = if (checked) { { Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) } } else null)
            }
            val more = @Composable {
                if (onRemove != null) IconButton(onClick = { details = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Options for $name", tint = supporting)
                }
            }
            if (stacked) {
                Column(Modifier.padding(start = 12.dp, top = 12.dp, end = 4.dp, bottom = 4.dp)) {
                    Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) { label() }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).then(toggle)
                            .semantics { contentDescription = name }.padding(start = 54.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(selection, Modifier.weight(1f), color = foreground, style = MaterialTheme.typography.labelLarge)
                            control()
                        }
                        more()
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(end = if (onRemove != null) 0.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).then(toggle).padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        label()
                        Spacer(Modifier.width(8.dp))
                        control()
                    }
                    more()
                }
            }
        }
    }
}

@Composable
internal fun PluginEmptyState(title: String, summary: String) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Row(Modifier.padding(WorkspaceSpacing.card), horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            PluginIllustration(PluginArt.PLUGIN, Modifier.size(48.dp))
            Column {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                Text(summary, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

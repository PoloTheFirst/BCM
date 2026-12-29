// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bookcovermatcher.plugins.PluginManager
import com.bookcovermatcher.plugins.PluginRow
import com.bookcovermatcher.plugins.PluginStatus
import com.bookcovermatcher.plugins.marketplaceEntries
import com.bookcovermatcher.ui.components.Panel
import com.bookcovermatcher.ui.theme.Palette

internal val pluginSections = listOf(
    "Image search" to listOf("reverse-image-discovery"),
    "Catalogue search" to listOf("dlsite", "ordinary-library"),
    "Shops and databases" to listOf("doujin-shop", "explicit-database"),
)

private fun pluginCaption(slug: String, fallback: String) = when (slug) {
    "reverse-image-discovery" -> "Google Lens, SauceNAO and IQDB"
    "dlsite" -> "Title, circle or work ID · Mature listings"
    "ordinary-library" -> "Open Library and Google Books"
    "doujin-shop" -> "Product links and shop search · Adult listings"
    "explicit-database" -> "Three in-app sources · Two browser links · Adult content"
    else -> fallback
}

@Composable
internal fun EditionPluginPanel(row: PluginRow, registry: List<PluginRow>, imported: Set<String>, manager: PluginManager) {
    if (row.descriptor.id != manager.catalogue?.parent) return
    val active = row.status == PluginStatus.ENABLED
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!active) Text(
            "Groups are paused. Turn on Plugin Marketplace to resume your choices or restore a group.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for ((section, slugs) in pluginSections) {
            val entries = slugs.mapNotNull { slug -> marketplaceEntries.find { it.slug == slug } }
                .filter { active || it.id in imported }
            if (entries.isEmpty()) continue
            Text(section, Modifier.padding(top = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Surface(
                Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column {
                    entries.forEachIndexed { index, entry -> key(entry.id) {
                        if (index > 0) HorizontalDivider(
                            Modifier.padding(start = 66.dp, end = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        val child = registry.firstOrNull { it.descriptor.id == entry.id }
                        if (child != null && entry.id in imported) {
                            PluginSwitchCard(child, manager, pluginCaption(entry.slug, entry.summary))
                        } else {
                            Row(Modifier.padding(WorkspaceSpacing.content), verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PluginIllustration(PluginArt.forId(entry.id), Modifier.size(44.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(entry.name, style = MaterialTheme.typography.titleSmall)
                                    Text(entry.summary, style = MaterialTheme.typography.bodySmall)
                                    when (child?.status) {
                                        null, PluginStatus.UNAVAILABLE -> Text("Unavailable in this build")
                                        PluginStatus.FETCHING -> Text("Restoring…")
                                        else -> {
                                            child.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                            FilledTonalButton(
                                                onClick = { manager.download(entry.id) },
                                                modifier = Modifier.heightIn(min = 48.dp),
                                            ) { Text(if (child.status == PluginStatus.FAILED) "Retry restore" else "Restore") }
                                        }
                                    }
                                }
                            }
                        }
                    } }
                }
            }
        }
    }
}

@Composable
internal fun EditionImportHelp(onOpenUrl: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (expanded) "Hide import guide" else "How to import plugins") }
    AnimatedVisibility(expanded) {
        Panel("Import guide") {
            Text("Included plugins", color = Palette.Text)
            Text("Open a plugin’s options for details or to remove it. Switches take effect immediately. You can restore a removed group from this app while the marketplace is on. If you removed the marketplace itself, choose Restore offline.", color = Palette.Muted)
            Text("Import a setup file", Modifier.padding(top = 12.dp), color = Palette.Text)
            Text("Choose Import plugin and select a .bcmplugin file in Downloads or $PLUGIN_DOCUMENTS_FOLDER. Turn on the new switch to use it.", color = Palette.Muted)
            Text("Only plugins built into this edition are supported. A setup file cannot install new code.", color = Palette.Muted)
            TextButton(onClick = { onOpenUrl("https://github.com/PoloTheFirst/BCM/blob/plugin/plugin-marketplace/plugins/manifests/marketplace.bcmplugin") }) {
                Text("Get marketplace.bcmplugin")
            }
        }
    }
}

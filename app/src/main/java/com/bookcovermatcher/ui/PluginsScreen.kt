// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.ui

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bookcovermatcher.plugins.PluginManager
import com.bookcovermatcher.plugins.PluginRow
import com.bookcovermatcher.plugins.PluginStatus
import com.bookcovermatcher.plugins.card
import com.bookcovermatcher.plugins.readPluginId
import com.bookcovermatcher.ui.components.Panel
import kotlinx.coroutines.*

internal const val PLUGIN_DOCUMENTS_FOLDER = "Documents/BookCoverMatcher/Plugins"

private object OpenPluginDocument : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).putExtra(
            DocumentsContract.EXTRA_INITIAL_URI,
            DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents", "primary:$PLUGIN_DOCUMENTS_FOLDER",
            ),
        )
}

@Composable
internal fun PluginsScreen(manager: PluginManager, onOpenUrl: (String) -> Unit) {
    val imported = manager.imported.collectAsStateWithLifecycle().value
    val registry = manager.rows.collectAsStateWithLifecycle().value
    val rows = registry.filter { it.descriptor.id in imported && manager.catalogue?.fetch?.containsKey(it.descriptor.id) != true }
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(OpenPluginDocument) { uri ->
        if (uri != null) scope.launch {
            message = try {
                val id = withContext(Dispatchers.IO) {
                    require(uri.scheme == "content")
                    requireNotNull(resolver.openInputStream(uri)).use(::readPluginId)
                }
                manager.importDescriptor(id)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { "Import failed. Choose a valid .bcmplugin file and try again." }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Plugins", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        val marketplace = manager.catalogue
        val canRestore = marketplace != null && marketplace.parent in marketplace.bundled &&
            marketplace.parent !in imported
        if (canRestore) {
            Surface(
                modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Column(Modifier.padding(WorkspaceSpacing.card), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PluginIllustration(PluginArt.MARKET, Modifier.size(50.dp))
                        Text("Plugin Marketplace", style = MaterialTheme.typography.titleMedium)
                    }
                    Text("Restore from this app, then turn it on to resume your saved groups.",
                        style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { scope.launch { message = manager.restoreMarketplace() } }) {
                        Text("Restore offline")
                    }
                }
            }
        }
        message?.let {
            Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium)
        }
        for (row in rows) key(row.descriptor.id) {
            val caption = if (row.descriptor.id == marketplace?.parent) {
                val groups = registry.filter { it.descriptor.id in imported && it.descriptor.id in marketplace.fetch }
                val active = groups.count { it.status == PluginStatus.ENABLED }
                if (row.status == PluginStatus.ENABLED) "$active of ${groups.size} plugins on"
                else "Turn on to use your installed plugins."
            } else row.descriptor.description
            PluginSwitchCard(row, manager, caption)
            EditionPluginPanel(row, registry, imported, manager)
            row.card?.let { card ->
                Panel(card.title) { Text(card.body, style = MaterialTheme.typography.bodyMedium) }
            }
        }
        if (rows.isEmpty() && !canRestore) PluginEmptyState(
            "No imported plugins",
            "Choose a .bcmplugin file to add a plugin supported by this edition.",
        )
        HorizontalDivider(Modifier.padding(vertical = 6.dp))
        FilledTonalButton(modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), onClick = {
            try { picker.launch(arrayOf("*/*")) }
            catch (_: android.content.ActivityNotFoundException) { message = "No document picker is available." }
        }) { Text("Import plugin") }
        EditionImportHelp(onOpenUrl)
    }
}

@Composable
internal fun PluginSwitchCard(row: PluginRow, manager: PluginManager, caption: String) {
    val id = row.descriptor.id
    val paused = row.status == PluginStatus.PAUSED
    var removing by rememberSaveable(id) { mutableStateOf(false) }
    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text("Remove ${row.descriptor.name}?") },
            text = {
                Text(when {
                    id == manager.catalogue?.parent -> "All groups will pause. Their settings and your records will stay on this device."
                    manager.catalogue?.bundled?.containsKey(id) == true -> "You can restore this group offline. Your saved records will stay on this device."
                    else -> "You will need the setup file to import this plugin again."
                })
            },
            confirmButton = { TextButton(onClick = { removing = false; manager.remove(id) }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = false }) { Text("Cancel") } },
        )
    }
    PluginSettingRow(
        name = row.descriptor.name,
        art = PluginArt.forId(id),
        caption = caption,
        grouped = manager.catalogue?.fetch?.containsKey(id) == true,
        summary = row.descriptor.description,
        checked = row.status == PluginStatus.ENABLED || (paused && row.rememberedOn),
        enabled = row.status in setOf(PluginStatus.DISABLED, PluginStatus.ENABLED, PluginStatus.FAILED),
        status = when (row.status) {
            PluginStatus.ENABLING -> "Enabling…"
            PluginStatus.DISABLING -> "Disabling…"
            PluginStatus.PAUSED -> if (row.rememberedOn) "Paused · resumes on" else "Paused · stays off"
            else -> row.message
        },
        onToggle = { manager.toggle(id, it) },
        onRemove = { removing = true },
    )
}

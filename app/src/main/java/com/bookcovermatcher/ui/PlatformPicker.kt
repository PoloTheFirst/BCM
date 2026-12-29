// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bookcovermatcher.ProviderState
import com.bookcovermatcher.ProviderStatusUi
import com.bookcovermatcher.core.online.ProviderCatalog
import com.bookcovermatcher.core.online.ProviderLinks
import com.bookcovermatcher.core.online.SearchLimits

@Composable
fun PlatformPicker(
    providers: List<ProviderStatusUi>,
    query: String,
    onToggle: (String) -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val catalogues = providers.filterNot { it.manual }
    val shortcuts = providers.filter { it.manual || ProviderCatalog.byId(it.id)?.shortcutGroup != null }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (catalogues.isNotEmpty()) {
            val many = catalogues.size > 3
            var expanded by rememberSaveable { mutableStateOf(false) }
            val failures = catalogues.filter { it.state == ProviderState.BLOCKED || it.state == ProviderState.FAILED }
            val direct = providers.singleOrNull { it.searchUrl != null }?.takeIf { !it.manual }
            if (many) {
                val count = catalogues.count { it.selected }
                OutlinedButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("$count of ${catalogues.size} catalogues selected", style = MaterialTheme.typography.titleSmall)
                        if (!expanded && failures.isNotEmpty()) {
                            Text("${failures.size} unavailable", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(if (expanded) "Hide" else if (failures.isEmpty()) "Change" else "Review")
                }
            } else {
                Text("In-app catalogues", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            }
            val visible = when {
                !many || expanded -> catalogues
                direct != null -> listOf(direct)
                failures.size == 1 -> failures
                else -> emptyList()
            }
            visible.forEach { provider -> CatalogueCard(provider, onToggle, onOpenLink) }
        }
        if (shortcuts.isNotEmpty() && (shortcuts.any { it.searchUrl != null } || catalogues.none { it.searchUrl != null })) {
            BrowserShortcuts(shortcuts, query, catalogues.isEmpty(), onOpenLink)
        }
    }
}

@Composable
private fun CatalogueCard(provider: ProviderStatusUi, onToggle: (String) -> Unit, onOpen: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val selected = provider.selected
    val status = when (provider.state) {
        ProviderState.RESULTS, ProviderState.FAILED, ProviderState.BLOCKED -> provider.detail
        ProviderState.EMPTY -> "No match. Try a different title or open the site."
        ProviderState.SEARCHING -> "Searching…"
        ProviderState.SKIPPED -> provider.detail.takeIf { selected }
        else -> null
    }
    Surface(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainer,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            val grouped = ProviderCatalog.byId(provider.id)?.shortcutGroup != null
            val offerBrowser = !grouped || provider.state in listOf(ProviderState.BLOCKED, ProviderState.FAILED, ProviderState.EMPTY)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = maxWidth < 260.dp * LocalDensity.current.fontScale
                val toggle: @Composable () -> Unit = {
                    Row(
                        Modifier.fillMaxWidth().toggleable(
                            value = selected, role = Role.Checkbox, onValueChange = { onToggle(provider.id) },
                        ).heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Checkbox(checked = selected, onCheckedChange = null)
                        Text(provider.name, style = MaterialTheme.typography.titleSmall)
                    }
                }
                val open: @Composable (String) -> Unit = { url ->
                    TextButton(
                        onClick = { onOpen(url) },
                        modifier = (if (stacked) Modifier.fillMaxWidth() else Modifier).heightIn(min = 52.dp).semantics {
                            contentDescription = "Open ${provider.name} in browser"
                        },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = if (selected) colors.onSecondaryContainer else colors.primary,
                        ),
                    ) { Text(if (stacked) "Open in browser ↗" else "Open ↗", textAlign = TextAlign.Center) }
                }
                val url = provider.searchUrl?.takeIf { offerBrowser }
                when {
                    url == null -> toggle()
                    stacked -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { toggle(); open(url) }
                    else -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.weight(1f)) { toggle() }
                        open(url)
                    }
                }
            }
            if (status != null) Text(status, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrowserShortcuts(rows: List<ProviderStatusUi>, query: String, onlyBrowser: Boolean, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val terms = remember(query) { ProviderLinks.copyTerms(query) }
    var homes by rememberSaveable(query) { mutableStateOf(false) }
    val available = rows.filter { it.searchUrl != null }
    // A pasted shop link or a scoped ID should expose its only valid action immediately.
    val targeted = available.size < rows.size && available.isNotEmpty()
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (available.isEmpty()) {
        Text("No shortcut accepts this link. Enter a title or check the address.",
            style = MaterialTheme.typography.bodyMedium)
        return
    }
    if (!onlyBrowser && !targeted) OutlinedButton(
        onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) { Text(if (expanded) "Hide browser shortcuts" else "Browser shortcuts · ${available.size}") }
    if (expanded || onlyBrowser || targeted) {
        Surface(
            modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(Modifier.padding(WorkspaceSpacing.card), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Open in your browser", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (terms != null && !targeted) "Some sites contain adult material. If search fails, copy your text and open a home page."
                    else "Some sites contain adult material. Only the site you choose will open.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (terms != null && !targeted) {
                    OutlinedButton(
                        onClick = {
                            val clip = ClipData.newPlainText("Search", terms)
                            clip.description.extras = PersistableBundle().apply {
                                putBoolean("android.content.extra.IS_SENSITIVE", true)
                            }
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(clip)
                            if (android.os.Build.VERSION.SDK_INT < 33 && clipboard != null) {
                                Toast.makeText(context, "Search text copied", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) { Text("Copy search text", textAlign = TextAlign.Center) }
                    Row(
                        Modifier.fillMaxWidth().toggleable(homes, role = Role.Switch) { homes = it }.heightIn(min = 52.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Open home pages", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = homes, onCheckedChange = null)
                    }
                }
                val groups = available.groupBy { ProviderCatalog.byId(it.id)?.shortcutGroup ?: "Other sites" }
                for ((name, shortcuts) in groups) {
                    Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary)
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val columns = if (maxWidth >= 300.dp * LocalDensity.current.fontScale) 2 else 1
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (line in shortcuts.chunked(columns)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    for (row in line) {
                                        val home = homes && terms != null && !targeted
                                        val url = if (home) ProviderCatalog.byId(row.id)?.landingUrl else row.searchUrl
                                        if (url == null) continue
                                        FilledTonalButton(
                                            onClick = { onOpen(url) },
                                            modifier = Modifier.weight(1f).heightIn(min = 52.dp).semantics {
                                                contentDescription = "Open ${row.name} in browser, ${row.host}"
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                                        ) { Text("${row.name} ↗", textAlign = TextAlign.Center) }
                                    }
                                }
                            }
                        }
                    }
                }
                if (!targeted) {
                    val ids = available.filter { ProviderCatalog.byId(it.id)?.itemTemplate != null }
                    if (ids.isNotEmpty()) Text(
                        "To open an item by number, enter " + ids.joinToString { "${it.name} (${it.id}:123)" } + ".",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Set the maximum for online results. Offline cover matching has its own fixed limit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResultLimitPicker(limit: Int, onSelect: (Int) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(if (expanded) "Hide result limit" else "Up to $limit results · Change")
    }
    if (expanded) FlowRow(
        Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SearchLimits.OPTIONS.forEach { option ->
            FilterChip(
                selected = option == limit, onClick = { onSelect(option); expanded = false },
                modifier = Modifier.heightIn(min = 48.dp), label = { Text(option.toString()) },
            )
        }
    }
}

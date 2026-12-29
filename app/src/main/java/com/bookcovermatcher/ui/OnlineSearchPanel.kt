// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.ui

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bookcovermatcher.core.online.DistributionEdition
import com.bookcovermatcher.BridgeUi
import com.bookcovermatcher.CatalogueUi
import com.bookcovermatcher.OcrUi
import com.bookcovermatcher.OnlineSearchUi
import com.bookcovermatcher.online.OnlineSearchController
import com.bookcovermatcher.ocr.OcrEngineChoice
import com.bookcovermatcher.ui.components.Panel
import com.bookcovermatcher.ui.theme.Palette

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton

/** Bind the action to the destination and cover shown when the reader picked the result.
 * A later recomposition can offer a new action, but may not redirect an in-flight lookup. */
internal fun <T> guardedRecordAction(
    revision: Long,
    live: () -> OnlineSearchUi,
    canUseRecord: () -> Boolean,
    use: ((T) -> Unit)?,
): ((T) -> Unit)? {
    if (use == null) return null
    return { item ->
        val now = live()
        if (now.enabled && now.coverRevision == revision && canUseRecord()) use(item)
    }
}

/** Source search, catalogue lookup and transcription are independent tasks. */
@Composable
fun OnlineSearchPanel(
    ui: OnlineSearchUi,
    controller: OnlineSearchController,
    onOpenUrl: (String) -> Unit,
    onOpenPlugins: () -> Unit,
    bookmarkedKeys: Set<String>,
    wishlistedKeys: Set<String>,
    onToggleBookmark: (com.bookcovermatcher.ProductResultUi) -> Unit,
    onAddToWishlist: (com.bookcovermatcher.ProductResultUi) -> Unit,
    onBulkAdd: () -> Unit,
    onBookmarkAll: () -> Unit,
    canUseRecord: () -> Boolean,
    onToggleDiscoveryBookmark: (com.bookcovermatcher.ReverseCandidateUi) -> Unit = {},
    onAddDiscoveryToWishlist: (com.bookcovermatcher.ReverseCandidateUi) -> Unit = {},
    onBookmarkAllDiscovery: () -> Unit = {},
    hasCover: Boolean = false,
    onProductRecord: ((com.bookcovermatcher.ProductResultUi) -> Unit)? = null,
    onSourceRecord: ((com.bookcovermatcher.ReverseCandidateUi) -> Unit)? = null,
) {
    val sources = ui.reverse.providers.isNotEmpty()
    val catalogue = DistributionEdition.catalogueEnabled
    var task by rememberSaveable { mutableStateOf("") }
    var request by rememberSaveable { mutableStateOf(ui.coverToolsRequest) }
    LaunchedEffect(ui.coverToolsRequest) {
        if (request != ui.coverToolsRequest) {
            request = ui.coverToolsRequest
            task = ""
        }
    }
    val tasks = listOfNotNull("Image".takeIf { sources }, "Catalogue".takeIf { catalogue }, "Text")
    val current = task.takeIf { it in tasks } ?: tasks.first()
    if (tasks.size > 1) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth < 260.dp || LocalDensity.current.fontScale > 1.5f
            if (stacked) {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (name in tasks) SearchTask(name, current == name, Modifier.fillMaxWidth()) { task = name }
                }
            } else {
                Row(Modifier.fillMaxWidth().selectableGroup().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (name in tasks) SearchTask(name, current == name,
                        Modifier.weight(if (name == "Catalogue") 1.35f else 1f).fillMaxHeight()) { task = name }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    Panel(null) {
        Column(Modifier.padding(WorkspaceSpacing.nestedPanel)) {
            val local = OcrEngineChoice.fromId(ui.ocrEngine).isPaddle
            if (current == "Text") {
                LaunchedEffect(ui.ocrEngine, ui.enabled) { controller.checkBridge() }
                OcrEngineSection(ui, controller)
            }
            if (current != "Text" || !local) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Use online services", style = MaterialTheme.typography.titleSmall)
                        Text(if (!ui.enabled) "Turn on to continue. Your cover stays here until you send it."
                            else "You choose when to send an image or a query.",
                            style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(checked = ui.enabled, onCheckedChange = controller::setEnabled,
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Use online services" })
                }
                if (!ui.enabled) return@Column
                Spacer(Modifier.height(12.dp))
            }
            when (current) {
                "Text" -> OcrSection(ui, controller, hasCover) { line ->
                    controller.setQuery(line)
                    task = "Catalogue"
                }
                "Catalogue" -> CatalogueSection(
                    ui, controller, onOpenUrl, onOpenPlugins, bookmarkedKeys, wishlistedKeys,
                    onToggleBookmark, onAddToWishlist, onBulkAdd, onBookmarkAll,
                    guardedRecordAction(ui.coverRevision, { controller.ui.value }, canUseRecord, onProductRecord),
                )
                "Image" -> ReverseImageSection(
                    ui, controller, onOpenUrl, bookmarkedKeys, wishlistedKeys, onToggleDiscoveryBookmark,
                    onAddDiscoveryToWishlist, onBookmarkAllDiscovery, hasCover,
                    guardedRecordAction(ui.coverRevision, { controller.ui.value }, canUseRecord, onSourceRecord),
                    onCatalogue = { controller.setQuery(it); task = "Catalogue" },
                )
            }
        }
    }
}

@Composable
private fun SearchTask(name: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier.heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
        .background(if (selected) scheme.primary else scheme.surfaceContainerHigh)
        .selectable(selected = selected, role = Role.Tab, onClick = onClick)
        .padding(horizontal = 6.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(name, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            color = if (selected) scheme.onPrimary else scheme.onSurface)
    }
}

/**
 * The OCR engine selector for READ THE COVER.
 *
 * Two named engines, one selected at a time, persisted by [OnlineSearchController.selectOcrEngine].
 * Selection and availability are shown separately: the chips say what is *selected*, the line below
 * says whether that engine can actually run. A selected engine that cannot run is reported as
 * unavailable — it is never swapped for the other one behind the user's back.
 */
@Composable
private fun OcrEngineSection(ui: OnlineSearchUi, controller: OnlineSearchController) {
    val selected = OcrEngineChoice.fromId(ui.ocrEngine)
    Text("Read printed text", style = MaterialTheme.typography.titleLarge)
    Text(
        if (DistributionEdition.catalogueEnabled) "Copy a line or select it for your catalogue query."
        else "Choose how to read the cover, then copy the text you need.",
        color = Palette.Muted,
        fontSize = 12.sp,
    )
    Spacer(Modifier.height(8.dp))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val options = OcrEngineChoice.ALL.sortedByDescending { it.isPaddle }
        if (maxWidth < 280.dp || LocalDensity.current.fontScale > 1.22f) {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                options.forEach { option ->
                    EngineChip(option, option == selected, Modifier.fillMaxWidth()) { controller.selectOcrEngine(option.id) }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().selectableGroup().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                options.forEach { option ->
                    EngineChip(option, option == selected, Modifier.weight(1f).fillMaxHeight()) {
                        controller.selectOcrEngine(option.id)
                    }
                }
            }
        }
    }
    if (selected.isPaddle || ui.enabled) BridgeLine(selected, ui.bridge)
}

/** One selectable engine. Radio-button semantics, because exactly one can be active. */
@Composable
private fun EngineChip(
    choice: OcrEngineChoice,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.large)
            .background(if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(WorkspaceSpacing.content),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RadioButton(selected = selected, onClick = null)
            Text(choice.shortLabel, color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            when (choice) {
                OcrEngineChoice.CHROME_LENS -> "Online · sends cover to Google"
                OcrEngineChoice.PADDLE_OCR -> "PP-OCRv6 Medium · on device"
            },
            color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/**
 * The user-controllable secondary-source switch.
 *
 * Open Library and Google Books are supplementary general-book sources: they must never dominate doujin
 * discovery, and switching them off has to mean "not queried", not "searched and empty".
 */
@Composable
private fun SecondarySourcesRow(ui: OnlineSearchUi, controller: OnlineSearchController) {
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("General-book sources", color = Palette.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(
                "Include Open Library and Google Books.",
                color = Palette.Muted,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "General-book sources" },
            checked = ui.reverse.secondarySources,
            onCheckedChange = controller::setSecondarySources,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Palette.OnAccent,
                checkedTrackColor = Palette.Accent,
                uncheckedThumbColor = Palette.Muted,
                uncheckedTrackColor = Palette.Navy650,
            ),
        )
    }
}


// ---------------------------------------------------------------------------------------------
// A · OCR
// ---------------------------------------------------------------------------------------------

@Composable
private fun BridgeLine(choice: OcrEngineChoice, bridge: BridgeUi) {
    val (dot, text) = when (bridge) {
        // Availability, not selection: the chips above already say what is selected.
        BridgeUi.Checking -> Palette.Muted to "Checking ${choice.shortLabel}…"
        is BridgeUi.Ready -> Palette.Ok to "${choice.label} ready · ${bridge.library} ${bridge.version}"
        is BridgeUi.Unavailable -> Palette.Danger to "${choice.shortLabel} unavailable — ${bridge.reason}"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.padding(top = 5.dp).size(7.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(7.dp))
        Text(text, color = Palette.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun OcrSection(ui: OnlineSearchUi, controller: OnlineSearchController, hasCover: Boolean, useLine: (String) -> Unit) {
    val selected = OcrEngineChoice.fromId(ui.ocrEngine)
    Spacer(Modifier.height(10.dp))
    if (ui.ocr is OcrUi.Running) {
        BusyRow(ui.ocr.label, controller::cancel)
        return
    }
    Button(
        onClick = controller::readCover, enabled = hasCover && !ui.isBusy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(if (selected.isPaddle) "Read on device" else "Send to Google for text") }
    when (val ocr = ui.ocr) {
        is OcrUi.Failed -> Text(ocr.message, color = Palette.Danger, style = MaterialTheme.typography.bodyMedium)
        is OcrUi.NoText -> Text("No text found. Try a closer crop or a clearer image.", color = Palette.Muted)
        is OcrUi.Done -> {
            Text("Read by ${ocr.engine}", style = MaterialTheme.typography.titleSmall)
            OcrTextField(ocr.text)
            ocr.translatedText?.let {
                Text("Translation", style = MaterialTheme.typography.titleSmall)
                OcrTextField(it)
            }
            if (DistributionEdition.catalogueEnabled) {
                Text("Choose a line to edit before searching", style = MaterialTheme.typography.titleSmall)
                listOfNotNull(ocr.text, ocr.translatedText).flatMap { it.lines() }.map { it.trim() }
                    .filter { it.isNotEmpty() }.distinct().take(18).forEach { line ->
                        TextButton(onClick = { useLine(line) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(line) }
                    }
            }
        }
        else -> Unit
    }
}

@Composable
private fun OcrTextField(value: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Palette.Navy900)
            .border(1.dp, Palette.Line, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        SelectionContainer {
            Text(
                value.ifEmpty { "—" },
                color = Palette.Text,
                fontSize = 12.sp,
            )
        }
    }
}


// ---------------------------------------------------------------------------------------------
// B · Catalogue search
// ---------------------------------------------------------------------------------------------

@Composable
private fun CatalogueSection(
    ui: OnlineSearchUi,
    controller: OnlineSearchController,
    onOpenUrl: (String) -> Unit,
    onOpenPlugins: () -> Unit,
    bookmarkedKeys: Set<String>,
    wishlistedKeys: Set<String>,
    onToggleBookmark: (com.bookcovermatcher.ProductResultUi) -> Unit,
    onAddToWishlist: (com.bookcovermatcher.ProductResultUi) -> Unit,
    onBulkAdd: () -> Unit,
    onBookmarkAll: () -> Unit,
    onRecord: ((com.bookcovermatcher.ProductResultUi) -> Unit)?,
) {
    Text("Search catalogues", style = MaterialTheme.typography.titleLarge)
    if (ui.providers.isEmpty()) {
        Text("No catalogue plugins are active. Enable an installed provider, import a compatible custom plugin, or use Plugin Marketplace.",
            color = Palette.Muted, fontSize = 13.sp)
        androidx.compose.material3.TextButton(onClick = onOpenPlugins) { Text("Open Plugins") }
        return
    }
    val searchable = ui.providers.any { !it.manual }

    OutlinedTextField(
        value = ui.query,
        onValueChange = controller::setQuery,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Title, ISBN, work ID or link") },
        supportingText = { Text("Try author:NAME, circle:NAME or an RJ code.") },
        maxLines = 2,
        keyboardOptions = KeyboardOptions(imeAction = if (searchable) ImeAction.Search else ImeAction.Done),
        keyboardActions = if (searchable) KeyboardActions(onSearch = { controller.search() }) else KeyboardActions.Default,
    )

    Spacer(Modifier.height(10.dp))

    if (searchable && ui.catalogue !is CatalogueUi.Running) {
        Button(onClick = { controller.search() }, enabled = ui.query.isNotBlank() && !ui.isBusy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Search selected platforms", textAlign = TextAlign.Center)
        }
    }
    if (ui.providers.any { com.bookcovermatcher.core.online.ProviderCapabilities.isSecondary(it.id) })
        SecondarySourcesRow(ui, controller)
    // Who is selected, what each one did, and the result maximum. Drawn before the results so a
    // partial answer can never look like a complete one.
    PlatformPicker(
        query = ui.query,
        providers = ui.providers,
        onToggle = controller::toggleProvider,
        onOpenLink = { url -> if (controller.canOpenPlatform(url)) onOpenUrl(url) },
    )
    Spacer(Modifier.height(10.dp))
    if (!searchable) return
    ResultLimitPicker(ui.resultLimit, controller::setResultLimit)
    Spacer(Modifier.height(10.dp))

    when (val catalogue = ui.catalogue) {
        is CatalogueUi.Running -> BusyRow("Searching the selected platforms for " + catalogue.query + " ...", controller::cancel)
        is CatalogueUi.Failed -> Text(catalogue.message, color = Palette.Danger, fontSize = 12.sp)
        is CatalogueUi.BrowserOnly -> {
            Text(catalogue.message, color = Palette.Warn, fontSize = 12.sp)
        }
        is CatalogueUi.SwitchedOff -> Text(catalogue.message, color = Palette.Warn, fontSize = 12.sp)
        is CatalogueUi.Empty -> {
            Text(
                "No selected platform has anything for " + catalogue.query + ". Try a shorter title.",
                color = Palette.Warn,
                fontSize = 12.sp,
            )
            catalogue.note?.let {
                Text(it, color = Palette.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        is CatalogueUi.Found -> {
            Text(
                buildString {
                    append(catalogue.items.size).append(" result(s) shown")
                    append(" \u00B7 max ").append(ui.resultLimit)
                    append(" \u00B7 ").append(catalogue.source)

                },
                color = Palette.Muted,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            catalogue.note?.let {
                Text(it, color = Palette.Warn, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
            }
            catalogue.items.forEachIndexed { index, item ->
                val shown = item.copy(
                    bookmarked = item.key in bookmarkedKeys,
                    wishlisted = item.key in wishlistedKeys,
                )
                ProductResultCard(
                    item = shown,
                    index = index,
                    onOpen = onOpenUrl,
                    onToggleBookmark = onToggleBookmark,
                    onAddToWishlist = onAddToWishlist,
                )
                if (onRecord != null) {
                    Spacer(Modifier.height(10.dp))
                    FilledTonalButton(onClick = { onRecord(item) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
                            contentDescription = "Use ${item.title} in record"
                        }) { Text("Use in record", textAlign = TextAlign.Center) }
                }
                Spacer(Modifier.height(16.dp))
            }

            FilledTonalButton(onClick = onBookmarkAll, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text("Bookmark all platform results", textAlign = TextAlign.Center)
            }
            Text("Saves the catalogue results above to Bookmarks.",
                modifier = Modifier.padding(top = 6.dp), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onBulkAdd, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text("Add entire result profile to wishlist", textAlign = TextAlign.Center)
            }
            Text("Choose a profile for workbook matches, catalogue results and eligible image matches.",
                modifier = Modifier.padding(top = 6.dp), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = controller::clearSession, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Clear session cache")
            }
        }
        CatalogueUi.Idle -> Unit
    }

}

@Composable
private fun BusyRow(label: String, onCancel: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            color = Palette.Accent,
            strokeWidth = 2.dp,
        )
        Text(
            label,
            color = Palette.Muted,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Start,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Cancel", color = MaterialTheme.colorScheme.error)
        }
    }
}

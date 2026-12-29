// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.ui

import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.saveable.rememberSaveable
import com.bookcovermatcher.ModelUi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import com.bookcovermatcher.AppTab
import com.bookcovermatcher.BusyUi
import com.bookcovermatcher.CatalogueUi
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.ProductResultUi
import com.bookcovermatcher.R
import com.bookcovermatcher.ResultUi
import com.bookcovermatcher.ResultsUi
import com.bookcovermatcher.SearchResultsTab
import com.bookcovermatcher.TargetUi
import com.bookcovermatcher.UiState
import com.bookcovermatcher.data.launchWorkbook
import com.bookcovermatcher.data.shortcut
import com.bookcovermatcher.WishlistSection
import com.bookcovermatcher.core.format.Formatting
import com.bookcovermatcher.core.search.MatchLevel
import com.bookcovermatcher.launcherComponent
import com.bookcovermatcher.ui.components.ButtonLabel
import com.bookcovermatcher.ui.components.CameraGlyph
import com.bookcovermatcher.ui.components.FieldLabel
import com.bookcovermatcher.ui.components.GradientButton
import com.bookcovermatcher.ui.components.JpegImage
import com.bookcovermatcher.ui.components.Panel
import com.bookcovermatcher.ui.components.ScreenHeading
import com.bookcovermatcher.ui.components.SegmentedTab
import com.bookcovermatcher.ui.components.SegmentedTabRow
import com.bookcovermatcher.ui.components.TargetGlyph
import com.bookcovermatcher.ui.components.dashedBorder
import com.bookcovermatcher.ui.theme.LocalDisplaySettings
import com.bookcovermatcher.ui.theme.Palette
import com.bookcovermatcher.ui.theme.isDark

/** What the buttons do that needs Android (permission prompts, document pickers, browser links). */
class ScreenActions(
    val onScan: () -> Unit,
    val onToggleAuto: () -> Unit,
    val onRestart: () -> Unit,
    val onPickWorkbook: () -> Unit,
    val onPickDrive: () -> Unit,
    val onPickImage: () -> Unit,
    val onOpenUrl: (String) -> Unit,
    val onImportModel: () -> Unit = {},
)

@Composable
internal fun WorkbookCommentsCard(ui: UiState, onOpen: () -> Unit) {
    val canBrowse = ui.workbook != null && !ui.workbookLoading
    ListItem(
        headlineContent = { Text("Workbook comments & images") },
        supportingContent = {
            Text(if (canBrowse) "Browse notes and images, or export an original image."
                else if (ui.workbookLoading) "Opening workbook…"
                else "Choose a workbook above to browse its contents.")
        },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .clickable(enabled = canBrowse, role = Role.Button, onClick = onOpen),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    )
}

/** Home: the existing capture + workbook workflow. Results are presented on the Search tab. */
@Composable
fun HomeScreen(ui: UiState, vm: MainViewModel, lifecycleOwner: LifecycleOwner, actions: ScreenActions) {
    var previewStreaming by remember(ui.cameraRestart) { mutableStateOf(false) }
    val cameraReady = ui.cameraWanted && ui.cameraLive && previewStreaming
    val layout = LocalWorkspace.current
    var confirmLens by remember(ui.target) { mutableStateOf(false) }
    fun discover() {
        vm.online.openCoverTools()
        vm.selectSearchTab(SearchResultsTab.ONLINE)
        vm.selectTab(AppTab.SEARCH)
    }
    val context = LocalContext.current
    fun sendToLens() {
        confirmLens = false
        val live = vm.ui.value
        if (ui.target == null || live.target !== ui.target || live.isBusy || live.workbookLoading ||
            live.libraryBusy || live.workbook !== ui.workbook || vm.online.discovery == null) return
        discover()
        vm.online.discovery?.shareCover(context, google = true)
    }
    if (confirmLens) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmLens = false },
        title = { Text("Send this cover to Google Lens?") },
        text = { Text("Google Lens receives this cover. Tap a result to import its link. BCM checks supported pages with your selected catalogues. Your workbook stays in BCM.") },
        confirmButton = {
            Button(onClick = { vm.online.setEnabled(true); sendToLens() }, modifier = Modifier.heightIn(min = 52.dp)) {
                Text("Turn on and search")
            }
        },
        dismissButton = { TextButton(onClick = { confirmLens = false }) { Text("Cancel") } },
    )
    val scanner: @Composable () -> Unit = {
        if (ui.cameraWanted) {
            CameraCard(
                state = ui, camera = vm.camera, lifecycleOwner = lifecycleOwner,
                captureEvents = vm.captureEvents, onLive = vm::onCameraLive, onError = vm::onCameraError,
                cameraReady = cameraReady, onPreviewStreamChanged = { previewStreaming = it },
            )
            ActionRow(ui, actions, cameraReady)
            WorkspaceActionPair { width ->
                TextButton(onClick = vm::closeCamera, modifier = width) { Text("Close camera") }
                TextButton(onClick = actions.onPickImage, modifier = width) { Text("Choose image") }
            }
            if (ui.target != null) CoverActions(ui, ::discover)
        } else {
            CoverStart(ui, actions, ::discover)
        }
        if (ui.coverLoading) Text("Preparing cover…", style = MaterialTheme.typography.bodyMedium)
        if (ui.target != null && ui.online.reverse.providers.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                Button(onClick = {
                    if (ui.online.enabled) sendToLens() else confirmLens = true
                }, enabled = !ui.isBusy && !ui.workbookLoading && !ui.libraryBusy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Search with Google Lens")
                }
                Text("Tap a match in Lens. BCM imports the link and fills the form from selected catalogues.",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.Muted)
            }
        }
        if (ui.target != null) {
            TextButton(onClick = vm::clearCover, enabled = !ui.isBusy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Clear cover and results") }
        }
    }
    val workbook: @Composable () -> Unit = {
        SpreadsheetPanel(ui, vm, actions)
        if (ui.workbook != null) {
            Spacer(Modifier.height(8.dp))
            WorkbookCommentsCard(ui, vm::openWorkbookComments)
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AppHeader()
        when (layout) {
            Workspace.SCAN -> {
                if (ui.workbook == null && ui.target == null && !ui.cameraWanted) {
                    workbook()
                    scanner()
                } else {
                    scanner()
                    workbook()
                }
            }
            Workspace.LIBRARY -> {
                if (!ui.cameraWanted) {
                    LaunchedEffect(vm) { vm.refreshSavedWorkbooks() }
                    workbook()
                    if (ui.savedWorkbooks.isNotEmpty()) Panel("Recent workbooks") {
                        Column(verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                            val shortcut = if (ui.workbook == null) ui.savedWorkbooks.shortcut(ui.launchWorkbookKey) else null
                            ui.savedWorkbooks.filterNot { it.id == shortcut?.id }.take(3).forEach { item ->
                                OutlinedButton(onClick = { vm.chooseSavedCopy(item) },
                                    enabled = !ui.libraryBusy && !ui.isBusy && !ui.workbookLoading,
                                    contentPadding = PaddingValues(WorkspaceSpacing.content),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { SavedWorkbookIdentity(item) }
                                }
                            }
                            TextButton(onClick = vm::openLibrary, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Manage workbooks")
                            }
                        }
                    }
                }
                scanner()
                if (ui.cameraWanted) workbook()
            }
            Workspace.GUIDED -> {
                var book by rememberSaveable { mutableStateOf(false) }
                SegmentedTabRow {
                    SegmentedTab("1  Cover", !book, Modifier.weight(1f)) { book = false }
                    SegmentedTab("2  Workbook", book, Modifier.weight(1f)) {
                        vm.closeCamera()
                        book = true
                    }
                }
                if (book) {
                    workbook()
                    TextButton(onClick = { book = false }) { Text("Back to cover") }
                } else {
                    scanner()
                    FilledTonalButton(onClick = { vm.closeCamera(); book = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Continue to workbook")
                    }
                }
            }
        }
        if (ui.offlineMatches.isNotEmpty()) {
            OutlinedButton(onClick = {
                vm.selectSearchTab(SearchResultsTab.WORKBOOK)
                vm.selectTab(AppTab.SEARCH)
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Review ${ui.offlineMatches.size} workbook matches") }
        }
    }
}

/**
 * Search destination — the "Search Results" screen of the workflow image.
 *
 * The picture puts `Workbook (n) / Online (n)` tabs above one result area and adds a `Bookmarks` tab
 * on the bookmark step. Implemented as three tabs whose labels carry live counts:
 *
 *  * **Workbook** — the offline comparison: spreadsheet controls, the top-5 rows, "Save this scan as
 *    a session". Rows stay comparison-only; they have no bookmark or remove controls.
 *  * **Online** — the whole online panel: OCR, the editable query, catalogue results and their
 *    per-card actions.
 *  * **Bookmarks** — the results of this search that are in the Bookmarks collection, plus
 *    `Bookmark all platform results`. Bookmarks are their own collection, so this tab never writes to a folder
 *    and never creates one.
 *
 * A mixed list is deliberately avoided: a workbook row is comparison output, an online record is a
 * catalogue entry, and they must not look alike. Tabs are navigation state only — switching never
 * cancels a request, clears the session cache or touches saved data.
 */
@Composable
fun SearchScreen(ui: UiState, vm: MainViewModel, actions: ScreenActions) {
    val found = (ui.online.catalogue as? CatalogueUi.Found)?.items.orEmpty()
    val bookmarkedHere = found.filter { it.key in ui.bookmarkedKeys }

    Column(Modifier.fillMaxWidth()) {
        ScreenHeading("Search")
        Spacer(Modifier.height(10.dp))
        if (LocalWorkspace.current == Workspace.GUIDED) SearchTaskPicker(ui, vm)
        else SegmentedTabRow {
            SegmentedTab(
                "Workbook",
                ui.searchTab == SearchResultsTab.WORKBOOK,
                Modifier.weight(1f),
            ) { vm.selectSearchTab(SearchResultsTab.WORKBOOK) }
            SegmentedTab(
                if (com.bookcovermatcher.core.online.DistributionEdition.catalogueEnabled) "Online" else "Read text",
                ui.searchTab == SearchResultsTab.ONLINE,
                Modifier.weight(1f),
            ) { vm.selectSearchTab(SearchResultsTab.ONLINE) }
            SegmentedTab(
                "Bookmarks",
                ui.searchTab == SearchResultsTab.BOOKMARKS,
                Modifier.weight(1f),
            ) { vm.selectSearchTab(SearchResultsTab.BOOKMARKS) }
        }
        Spacer(Modifier.height(12.dp))

        when (ui.searchTab) {
            SearchResultsTab.WORKBOOK -> WorkbookResultsTab(ui, vm, actions, hasOnline = found.isNotEmpty())
            SearchResultsTab.ONLINE -> OnlineResultsTab(ui, vm, actions)
            SearchResultsTab.BOOKMARKS -> BookmarksResultsTab(ui, vm, actions, found, bookmarkedHere)
        }
    }
}

/** Offline half of Search: the existing workbook controls, the comparison, and the two explicit saves. */
@Composable
private fun WorkbookResultsTab(ui: UiState, vm: MainViewModel, actions: ScreenActions, hasOnline: Boolean) {
    SpreadsheetPanel(ui, vm, actions)

    Spacer(Modifier.height(14.dp))
    Text(
        when {
            ui.offlineMatches.isNotEmpty() -> "Found ${ui.offlineMatches.size} workbook match(es)"
            ui.results === ResultsUi.Empty -> "No workbook match for this cover"
            else -> "No comparison yet"
        },
        color = Palette.Text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 8.dp),
    )
    ResultsPanel(ui.results)

    if (ui.offlineMatches.isNotEmpty()) {
        GradientButton(
            onClick = vm::saveOfflineSession,
            colors = Palette.YellowGradient,
            contentColor = Color(0xFF3A2A00),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            glow = Color(0xFFF0B400).copy(alpha = 0.5f),
        ) {
            Icon(Icons.Filled.Star, contentDescription = null, tint = Color(0xFF3A2A00), modifier = Modifier.size(20.dp))
            ButtonLabel("Save this scan as a session", Color(0xFF3A2A00))
        }
        Text(
            "Saves one session (the five comparison results) into a folder you choose. It never creates a folder by itself.",
            modifier = Modifier.padding(top = 6.dp),
            color = Palette.Muted,
            fontSize = 10.sp,
        )
    }

    // Bulk add and per-item add stay different actions: this one keeps the comparison rows inside one
    // session, while a card's `Add to wishlist` adds exactly that one item.
    if (ui.offlineMatches.isNotEmpty() || hasOnline) {
        Spacer(Modifier.height(12.dp))
        GradientButton(
            onClick = vm::addResultProfileToWishlist,
            colors = Palette.GreenGradient,
            contentColor = Color.White,
            modifier = Modifier.fillMaxWidth(),
            minHeight = 46.dp,
        ) { ButtonLabel("Add entire result profile to wishlist", Color.White, 13.5f) }
        Text(
            "One session in the folder you choose: the workbook top-5 plus every online result currently found.",
            modifier = Modifier.padding(top = 6.dp),
            color = Palette.Muted,
            fontSize = 10.sp,
        )
    }
}

/** Online half of Search: the existing online panel, now the only content of its own tab. */
@Composable
private fun OnlineResultsTab(ui: UiState, vm: MainViewModel, actions: ScreenActions) {
    CoverStrip(ui, actions.onPickImage)
    Spacer(Modifier.height(8.dp))
    val canAdd = ui.workbook != null && !ui.workbookLoading && !ui.isBusy && !ui.libraryBusy
    if (ui.workbook == null && (ui.online.reverse.candidates.isNotEmpty() || ui.online.catalogue is CatalogueUi.Found ||
            (ui.target != null && ui.online.reverse.providers.isNotEmpty()))) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ui.savedWorkbooks.shortcut(ui.launchWorkbookKey)?.let { book ->
                WorkbookShortcut(book, !ui.workbookLoading && !ui.libraryBusy && !ui.isBusy, vm::chooseSavedCopy)
            }
            if (ui.savedWorkbooks.isNotEmpty()) {
                FilledTonalButton(onClick = vm::openSavedWorkbookPicker, enabled = !ui.workbookLoading,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Open a saved workbook") }
            }
            TextButton(onClick = actions.onPickWorkbook, enabled = !ui.workbookLoading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Choose a workbook to add records") }
        }
    }
    if (ui.coverLoading) Text("Preparing cover…", style = MaterialTheme.typography.bodyMedium)
    OnlineSearchPanel(
        hasCover = ui.target != null && !ui.coverLoading,
        canUseRecord = {
            val live = vm.ui.value
            live.workbook === ui.workbook && live.target === ui.target && vm.records.ui.value == null &&
                live.tab == AppTab.SEARCH && !live.comments.open && !live.isBusy && !live.libraryBusy && !live.workbookLoading
        },
        onProductRecord = if (canAdd) { item ->
            vm.openRecordEditor(item.title, item.artistNames.joinToString(), item.circle, item.detailUrl,
                identifier = item.identifier, price = item.price, publisher = item.publisher, isbns = item.isbns)
        } else null,
        onSourceRecord = if (canAdd) { item ->
            vm.openRecordEditor(item.title, item.author, item.circle, item.sourceUrl,
                identifier = item.productId, price = item.price, publisher = item.publisher)
        } else null,
        ui = ui.online,
        controller = vm.online,
        onOpenPlugins = { vm.selectTab(AppTab.PLUGINS) },
        onOpenUrl = actions.onOpenUrl,
        bookmarkedKeys = ui.bookmarkedKeys,
        wishlistedKeys = ui.wishlistedKeys,
        onToggleBookmark = vm::toggleBookmark,
        onAddToWishlist = vm::addResultToWishlist,
        onBulkAdd = vm::addResultProfileToWishlist,
        onBookmarkAll = vm::bookmarkAllResults,
        onToggleDiscoveryBookmark = vm::toggleDiscoveryBookmark,
        onAddDiscoveryToWishlist = vm::addDiscoveryToWishlist,
        onBookmarkAllDiscovery = vm::bookmarkAllDiscoveryResults,
    )
}

/** The workflow image's fourth step: the `Bookmarks` tab of the results screen. */
@Composable
private fun BookmarksResultsTab(
    ui: UiState,
    vm: MainViewModel,
    actions: ScreenActions,
    found: List<ProductResultUi>,
    bookmarked: List<ProductResultUi>,
) {
    Panel("Bookmarks") {
        Text(
            "Results are saved to the Bookmarks collection (also linked to your wishlist profile if selected).",
            color = Palette.Muted,
            fontSize = 10.5.sp,
        )
        GradientButton(
            onClick = vm::bookmarkAllResults,
            colors = Palette.NavyGradient,
            contentColor = Palette.Text,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            minHeight = 44.dp,
        ) { ButtonLabel("Bookmark all platform results", Palette.Text, 13f) }
        Text(
            if (found.isEmpty()) {
                "Nothing to bookmark yet \u2014 run a catalogue search on the Online tab."
            } else {
                "Saves all ${found.size} platform result(s) of this search to Bookmarks. No folder is created, and " +
                    "reverse-image discovery results are not included."
            },
            modifier = Modifier.padding(top = 6.dp),
            color = Palette.Muted,
            fontSize = 10.sp,
        )
        Text(
            "The collection holds ${ui.bookmarks.size} bookmark(s); the list below is only this search.",
            modifier = Modifier.padding(top = 6.dp),
            color = Palette.Accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
    }

    Spacer(Modifier.height(8.dp))
    if (bookmarked.isEmpty()) {
        EmptyNote(
            if (found.isEmpty()) {
                "No online results in this search yet."
            } else {
                "None of these ${found.size} result(s) is bookmarked yet. Use the bookmark action on a card, or " +
                    "Bookmark all platform results."
            },
        )
    } else {
        bookmarked.forEachIndexed { index, item ->
            ProductResultCard(
                item = item.copy(bookmarked = true, wishlisted = item.key in ui.wishlistedKeys),
                index = index,
                onOpen = actions.onOpenUrl,
                onToggleBookmark = vm::toggleBookmark,
                onAddToWishlist = vm::addResultToWishlist,
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    // The collection outlives this search, so the full list lives on the Wishlist tab.
    GradientButton(
        onClick = {
            vm.selectWishlistSection(WishlistSection.BOOKMARKS)
            vm.selectTab(AppTab.WISHLIST)
        },
        colors = Palette.NavyGradient,
        contentColor = Palette.Text,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        minHeight = 44.dp,
    ) { ButtonLabel("Open the full Bookmarks collection", Palette.Text, 13f) }
}


// ---------------------------------------------------------------------------------------------
// Header
// ---------------------------------------------------------------------------------------------

@Composable
private fun HeaderBookIcon() {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val display = LocalDisplaySettings.current
    val dark = display.mode.isDark()
    val component = launcherComponent(context, display.palette)
    val icon = remember(context, configuration, dark, component) {
        val mode = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        val override = Configuration(configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode
        }
        val resources = context.createConfigurationContext(override)
        val entry = context.packageManager.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS)
        resources.getDrawable(entry.iconResource) as AdaptiveIconDrawable
    }
    Canvas(Modifier.size(48.dp).clip(MaterialTheme.shapes.medium)) {
        val side = size.minDimension.toInt()
        // Match the launcher's 72dp safe area inside the 108dp adaptive foreground.
        val inset = side / 4
        val canvas = drawContext.canvas.nativeCanvas
        icon.background.setBounds(0, 0, side, side)
        icon.background.draw(canvas)
        icon.foreground.setBounds(-inset, -inset, side + inset, side + inset)
        icon.foreground.draw(canvas)
    }
}

@Composable
private fun AppHeader() {
    Column(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            HeaderBookIcon()
            Text(
                stringResource(R.string.app_name),
                modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineLarge, fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Buttons under the camera
// ---------------------------------------------------------------------------------------------

@Composable
private fun ActionRow(ui: UiState, actions: ScreenActions, cameraReady: Boolean) {
    // When off, either action can request permission and start the camera.
    val actionsEnabled = !ui.isBusy && (!ui.cameraWanted || cameraReady)
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        val stackCapture = maxWidth < 400.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            val captureWidth = if (stackCapture) Modifier.fillMaxWidth() else Modifier.weight(1f)
            val halo = if (!actionsEnabled) Modifier else Modifier.dropShadow(
                ButtonDefaults.shape, Shadow(radius = 9.dp, color = scheme.primary.copy(alpha = 0.38f)),
            )
            Button(
                onClick = actions.onScan,
                shapes = ButtonDefaults.shapes(),
                enabled = actionsEnabled,
                modifier = captureWidth.heightIn(min = 56.dp).then(halo),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            ) {
                CameraGlyph(LocalContentColor.current)
                Spacer(Modifier.width(8.dp))
                Text("Scan Book Cover", style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
            FilledTonalToggleButton(
                checked = ui.autoScan,
                onCheckedChange = { actions.onToggleAuto() },
                enabled = actionsEnabled,
                modifier = (if (stackCapture) Modifier.weight(1f) else Modifier).heightIn(min = 52.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                TargetGlyph(LocalContentColor.current, size = 18.dp)
                Spacer(Modifier.width(6.dp))
                Text("Auto-scan", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedIconButton(onClick = actions.onRestart, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Refresh, contentDescription = "Restart camera")
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Offline controls - spreadsheet, range, image, match
// ---------------------------------------------------------------------------------------------

@Composable
private fun SpreadsheetPanel(ui: UiState, vm: MainViewModel, actions: ScreenActions) {
    var rangeOpen by rememberSaveable { mutableStateOf(false) }
    val active = ui.workbook
    var switching by remember(active) { mutableStateOf(false) }
    var destination by remember(active) { mutableStateOf("Checking update access…") }
    val visible = remember(ui.savedWorkbooks, active) { ui.savedWorkbooks.launchWorkbook(active?.savedKey) }
    val shortcut = remember(ui.savedWorkbooks, ui.launchWorkbookKey) { ui.savedWorkbooks.shortcut(ui.launchWorkbookKey) }
    LaunchedEffect(active, visible) { if (active != null) destination = vm.recordDestination(active) }
    Panel(if (active == null) "Choose a workbook" else "Workbook") {
        val ready = !ui.workbookLoading && !ui.isBusy && !ui.libraryBusy
        if (active == null) {
            if (shortcut != null && !ui.workbookLoading) WorkbookShortcut(shortcut, ready, vm::chooseSavedCopy)
            else Text(if (ui.workbookLoading) "Opening workbook…" else "Open an Excel file, then choose a cover for each new record.",
                color = Palette.Muted, style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(visible?.displayName ?: active.name, style = MaterialTheme.typography.titleMedium)
            if (visible != null && visible.displayName != visible.originalName) {
                Text(visible.originalName, style = MaterialTheme.typography.bodyMedium, color = Palette.Muted)
            }
            if (visible != null) SavedCopyDetails(visible)
            Text(destination, Modifier.padding(vertical = WorkspaceSpacing.nestedPanel), color = Palette.Muted,
                style = MaterialTheme.typography.bodyMedium)
            WorkspaceActionPair { width ->
                Button(onClick = { vm.openRecordEditor() }, enabled = ready, modifier = width,
                    contentPadding = PaddingValues(WorkspaceSpacing.content)) { Text("Add record") }
                OutlinedButton(onClick = { switching = !switching }, enabled = ready, modifier = width,
                    contentPadding = PaddingValues(WorkspaceSpacing.content)) { Text(if (switching) "Keep workbook" else "Switch workbook") }
            }
            if (active.savedKey != null) {
                Spacer(Modifier.height(WorkspaceSpacing.content))
                LaunchWorkbookOption(checked = ui.launchWorkbookKey == active.savedKey, enabled = ready && visible != null) {
                    vm.setLaunchWorkbook(active, it)
                }
            }
            Text(if (ui.target == null) "Scan a cover or tap Add record to type the details."
                else "Use a search result to fill the form, or tap Add record to enter details yourself.",
                modifier = Modifier.padding(top = WorkspaceSpacing.content),
                color = Palette.Muted, style = MaterialTheme.typography.bodyMedium)
        }
        if (active == null || switching) Column(verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
            modifier = Modifier.padding(top = WorkspaceSpacing.content)) {
        WorkspaceActionPair { width ->
            Button(onClick = actions.onPickDrive, enabled = ready,
                modifier = width, contentPadding = PaddingValues(WorkspaceSpacing.content)) { Text("Google Drive") }
            OutlinedButton(onClick = { vm.openLibrary(); vm.openOneDriveBrowser() }, enabled = ready,
                modifier = width, contentPadding = PaddingValues(WorkspaceSpacing.content)) { Text("OneDrive") }
        }
        WorkspaceActionPair { width ->
            FilledTonalButton(onClick = actions.onPickWorkbook, enabled = ready,
                modifier = width, contentPadding = PaddingValues(WorkspaceSpacing.content)) {
                Text(if (ui.workbook == null) "Choose file" else "Change file")
            }
            OutlinedButton(onClick = vm::openSavedWorkbookPicker, enabled = ready,
                modifier = width, contentPadding = PaddingValues(WorkspaceSpacing.content)) { Text("Saved") }
        }
        }
        if (ui.libraryBusy) Text("Checking workbook…", style = MaterialTheme.typography.bodyMedium)
        if (ui.workbook != null && (switching || ui.target != null)) {
            TextButton(onClick = { rangeOpen = !rangeOpen }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Cell range  ·  ${ui.rangeText}") }
            if (rangeOpen) RangeField(ui.rangeText, vm::setRange)
        }
        if (ui.tab == AppTab.SEARCH) CoverStrip(ui, actions.onPickImage)
        if (ui.busy != null) BusyCard(ui.busy, onCancel = vm::cancelMatch)
        else if (ui.model is ModelUi.Ready && ui.workbook != null && ui.target != null) {
            FilledTonalButton(onClick = vm::findTopMatches, enabled = ui.target != null && !ui.workbookLoading,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Filled.Search, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Find matches in this workbook")
            }
        }
    }
    if (ui.model !is ModelUi.Ready) {
        Spacer(Modifier.height(10.dp))
        SetupScreen(ui.model, actions.onImportModel)
    }
}

@Composable
private fun RangeField(value: String, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val border by animateColorAsState(if (focused) Palette.Accent else Palette.Line, tween(150), label = "rangeBorder")
    val focusManager = LocalFocusManager.current
    val shape = RoundedCornerShape(12.dp)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(
            color = Palette.Text,
            fontFamily = FontFamily.Monospace,
            fontSize = 16.sp,
            letterSpacing = 1.sp,
        ),
        cursorBrush = SolidColor(Palette.Accent),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clip(shape)
                    .background(Palette.Navy950)
                    .border(1.dp, border, shape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) { inner() }
        },
    )
}

@Composable
private fun BusyCard(busy: BusyUi, onCancel: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val progress = busy.progress
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(shape)
            .background(Palette.Navy900)
            .border(1.dp, Palette.Accent2.copy(alpha = 0.5f), shape)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), color = Palette.Accent2, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text(
                busy.label,
                modifier = Modifier.weight(1f),
                color = Palette.Text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, Palette.Line, RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onCancel)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text("Cancel", color = Palette.Muted, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Spacer(Modifier.height(10.dp))
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = Palette.Accent2,
                trackColor = Palette.Line,
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = Palette.Accent2,
                trackColor = Palette.Line,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Comparison results - comparison output only, no per-row actions
// ---------------------------------------------------------------------------------------------

@Composable
private fun ResultsPanel(results: ResultsUi) {
    Panel("Top 5 matches") {
        Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (results) {
                ResultsUi.Initial -> EmptyNote("No results yet \u2014 scan a cover, then press Link & Find Top 5.")
                ResultsUi.Empty -> EmptyNote("No matches to show.")
                is ResultsUi.Ranked -> {
                    results.items.forEachIndexed { i, item -> ResultRow(item, delayMs = i * 45) }
                    Text(
                        "Compared against ${results.comparedWith} image(s)",
                        color = Palette.Muted,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyNote(text: String) {
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .dashedBorder(Palette.Line, 12.dp)
            .padding(horizontal = 10.dp, vertical = 22.dp),
        color = Palette.Muted,
        fontSize = 13.sp,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun levelColor(level: MatchLevel): Color = when (level) {
    MatchLevel.HIGH -> Palette.Ok
    MatchLevel.MID -> Palette.Accent
    MatchLevel.LOW -> Palette.Warn
}

private fun levelGradient(level: MatchLevel): List<Color> = when (level) {
    MatchLevel.HIGH -> listOf(Color(0xFF0AA85F), Color(0xFF3DDC84))
    MatchLevel.MID -> listOf(Color(0xFF0A84C8), Color(0xFF00D4FF))
    MatchLevel.LOW -> listOf(Color(0xFFA06A00), Color(0xFFFFB020))
}

@Composable
private fun ResultRow(item: ResultUi, delayMs: Int) {
    val shape = MaterialTheme.shapes.large
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(item) {
        entrance.snapTo(0f)
        entrance.animateTo(1f, tween(220, delayMillis = delayMs))
    }
    val fraction by animateFloatAsState(
        targetValue = Formatting.barFraction(item.percent),
        animationSpec = tween(450, delayMillis = delayMs),
        label = "bar",
    )
    val color = levelColor(item.level)

    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = entrance.value
                translationY = (1f - entrance.value) * 6.dp.toPx()
            }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Palette.Accent.copy(alpha = 0.14f))
                .border(1.dp, Palette.Accent.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("#${item.rank}", color = Palette.Accent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        }
        JpegImage(
            item.thumbJpeg,
            Modifier.size(46.dp, 62.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, Palette.Line, RoundedCornerShape(8.dp)),
            "Match ${item.rank}",
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("Cell ", color = Palette.Text, fontSize = 13.sp)
                Text(item.cell, color = Palette.Accent, fontSize = 16.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            }
            Text(
                "cos ${Formatting.cosine(item.cosine)} \u00B7 ${item.source}",
                modifier = Modifier.padding(top = 2.dp),
                color = Palette.Muted,
                style = MaterialTheme.typography.bodySmall,
            )
            Box(
                Modifier
                    .padding(top = 7.dp)
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(Palette.Line),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(levelGradient(item.level))),
                )
            }
        }
        Text(
            Formatting.percent(item.percent) + "%",
            color = color,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

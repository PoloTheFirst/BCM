// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.annotation.SuppressLint
import android.util.Base64
import android.graphics.Bitmap
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.bookcovermatcher.vision.AndroidImageCodec
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import org.json.JSONArray
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.bookcovermatcher.AppTab
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.SearchResultsTab
import com.bookcovermatcher.ToastKind
import com.bookcovermatcher.core.online.ProductSearchDataSource
import com.bookcovermatcher.core.online.ProductSearchOutcome
import com.bookcovermatcher.online.DiscoveryRecord
import com.bookcovermatcher.online.LensProductTitle
import com.bookcovermatcher.online.LensCaption
import com.bookcovermatcher.online.LensPage
import com.bookcovermatcher.online.LensNavigation
import com.bookcovermatcher.online.ReverseDiscovery
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Plain page links carry no title. A single explicitly picked card may supply one. */
internal class LensImport(private val select: (String, String) -> Unit) : (String) -> Unit {
    override fun invoke(url: String) = select(url, "")
    operator fun invoke(url: String, caption: String) = select(url, caption)
}

/** Web search belongs to this single cover. No link or image is saved in the activity state. */
@Composable
internal fun LensSearchHost(
    vm: MainViewModel,
    lookup: (ProductSearchDataSource, String, Int) -> ProductSearchOutcome = ProductSearchDataSource::search,
    productTitle: suspend (String) -> String = LensProductTitle::lookup,
    browser: (@Composable (ReverseDiscovery.LensSearch, LensImport, () -> Unit, () -> Unit) -> Unit)? = null,
) {
    val discovery = vm.online.discovery ?: return
    val active by discovery.lens.collectAsState()
    var awaiting by rememberSaveable { mutableStateOf(false) }
    val search = active
    if (search == null) {
        if (awaiting) LaunchedEffect(discovery) {
            if (vm.restoreLensReturn()) vm.showToast("Cover restored. Tap Search to try again.", ToastKind.INFO)
            awaiting = false
        }
        return
    }
    key(search) {
        val context = LocalContext.current
        var prepared by remember { mutableStateOf(false) }
        var external by remember { mutableStateOf(!search.google) }
        var picked by remember { mutableStateOf<Pair<String, String>?>(null) }
        val workbook = remember { vm.ui.value.workbook }
        val cover = remember { vm.ui.value.target }
        fun stillSelected(): Boolean {
            val state = vm.ui.value
            return discovery.current(search) && cover != null && state.target === cover &&
                state.workbook === workbook && !state.workbookLoading && !state.libraryBusy && !state.isBusy &&
                !state.comments.open && vm.records.ui.value == null
        }
        fun finish(keepBackup: Boolean = false) {
            if (discovery.lens.value !== search) return
            awaiting = false
            if (!keepBackup) vm.discardLensReturn()
            discovery.finishLens(search)
        }
        LaunchedEffect(search) {
            // On rotation after a tap the source is already available in the review panel.
            // Never send another cover or start a duplicate lookup during recreation.
            if (search.imported) {
                finish()
                return@LaunchedEffect
            }
            if (!stillSelected()) {
                finish()
                return@LaunchedEffect
            }
            if (!search.submitted) awaiting = vm.prepareLensReturn()
            if (stillSelected()) prepared = true else finish()
        }
        if (prepared && external) {
            LaunchedEffect(search) { finish(stillSelected() && discovery.externalSearch(context, search)) }
        } else if (prepared) {
            val url = picked?.first
            if (url != null) LaunchedEffect(url) {
                if (!stillSelected()) {
                    finish()
                    return@LaunchedEffect
                }
                var caption = LensCaption.title(picked?.second.orEmpty(), url)
                val record = discovery.sourceLink(url, "")?.let(DiscoveryRecord::prepare)
                if (record == null || !discovery.addSourceLink(url, caption)) {
                    vm.showToast("Could not use that page. Choose another result.", ToastKind.INFO)
                    finish()
                    return@LaunchedEffect
                }
                search.imported = true
                discovery.showLinkForm(false)
                vm.online.openCoverTools()
                vm.selectSearchTab(SearchResultsTab.ONLINE)
                vm.selectTab(AppTab.SEARCH)
                val request = DiscoveryRecord.request(record)
                val source = request?.let { vm.online.selectedRecordSource(it.providerId) }
                // Publish the link before any network request so cancellation keeps a usable result.
                // Only the explicitly chosen public item can supply a missing caption.
                if (request == null && caption.isBlank() && LensProductTitle.supports(url) && stillSelected()) {
                    val resolved = try {
                        productTitle(url)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) { "" }
                    if (!stillSelected() || vm.ui.value.tab != AppTab.SEARCH) {
                        finish()
                        return@LaunchedEffect
                    }
                    if (resolved.isNotBlank() && discovery.addSourceLink(url, resolved)) caption = resolved
                    else vm.showToast("Link imported. No title found on the product page.", ToastKind.INFO)
                }
                if (workbook != null && request != null && stillSelected()) {
                    // An exact product link can fill the URL and item ID locally even when a
                    // provider is disabled. Only an explicitly selected provider receives a query.
                    val result = if (source == null) null else try {
                        withContext(Dispatchers.IO) { DiscoveryRecord.enrich(record, lookup(source, request.query, 1)) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) { null }
                    if (stillSelected() && vm.online.selectedRecordSource(request.providerId) === source &&
                        vm.ui.value.tab == AppTab.SEARCH) {
                        if (source == null) vm.showToast("Link imported. Fill in the missing details.", ToastKind.INFO)
                        else if (result == null) discovery.reportRecordFallback(request.providerName)
                        val item = result ?: record
                        vm.openRecordEditor(item.title.ifBlank { caption }, item.author, item.circle, item.sourceUrl,
                            identifier = item.productId, price = item.price, publisher = item.publisher)
                    }
                } else if (workbook != null && (caption.isNotBlank() || LensProductTitle.supports(url)) && stillSelected() &&
                    vm.ui.value.tab == AppTab.SEARCH) {
                    vm.openRecordEditor(title = caption, url = record.sourceUrl)
                }
                finish()
            }
            Dialog(onDismissRequest = { finish() }, properties = DialogProperties(
                usePlatformDefaultWidth = false, dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.SecureOn,
            )) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    if (url == null) {
                        val take = LensImport { link, caption ->
                            if (picked == null && stillSelected()) picked = link to caption
                        }
                        if (browser != null) browser(search, take, { external = true }, { finish() })
                        else LensBrowser(search, take, { external = true }, { finish() }, onCard = take::invoke) { image ->
                            if (picked == null && stillSelected()) {
                                finish()
                                vm.reviewLensImage(AndroidImageCodec.toPixelImage(image))
                            }
                        }
                    } else {
                        Column(Modifier.safeDrawingPadding().padding(WorkspaceSpacing.section), verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                            Text(if (LensProductTitle.supports(url)) "Checking the selected shop for a title…" else "Checking the selected page…", style = MaterialTheme.typography.titleMedium)
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            TextButton(onClick = { finish() }) { Text("Cancel lookup") }
                        }
                    }
                }
            }
        }
    }
}

/** The initial checks catch asynchronous rendering. Lazy results may appear much later,
 * so a settled scroll rechecks the current page without replaying the upload. */
internal suspend fun WebView.watchLensProducts(
    initialChecks: List<Long> = listOf(120L, 650L, 1800L, 4000L, 8000L),
    onMatches: (List<LensPage.Match>) -> Unit,
) = coroutineScope {
    val scrolls = Channel<Unit>(Channel.CONFLATED)
    var latest = 0L
    fun inspect() {
        val page = url ?: return
        if (!isActive || !isAttachedToWindow || LensPage.route(page, false) != LensPage.Route.Search) return
        val ticket = ++latest
        evaluateJavascript(LensPage.RESULT_LINKS) { data ->
            if (!isActive || ticket != latest || !isAttachedToWindow || url != page) return@evaluateJavascript
            val urls = runCatching { JSONArray(data) }.getOrNull() ?: return@evaluateJavascript
            onMatches(LensPage.products((0 until urls.length()).asSequence().map { urls.optString(it) }))
        }
    }
    setOnScrollChangeListener { _, _, _, _, _ -> scrolls.trySend(Unit) }
    try {
        launch {
            for (wait in initialChecks) {
                delay(wait)
                inspect()
            }
        }
        scrolls.receiveAsFlow().collectLatest {
            delay(400)
            inspect()
        }
    } finally {
        setOnScrollChangeListener(null)
        scrolls.close()
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun LensBrowser(
    search: ReverseDiscovery.LensSearch,
    onLink: (String) -> Unit,
    external: () -> Unit,
    close: () -> Unit,
    onCard: ((String, String) -> Unit)? = null,
    useImage: (Bitmap) -> Unit = {},
) {
    var tab by remember { mutableStateOf<Pair<String, String>?>(null) }
    var error by remember { mutableStateOf(search.submitted) }
    var ready by remember { mutableStateOf(false) }
    var resultPage by remember { mutableStateOf<WebView?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var matches by remember { mutableStateOf(emptyList<LensPage.Match>()) }
    var checked by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    var safety by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<LensSelection?>(null) }
    var requestId by remember { mutableIntStateOf(0) }
    fun invalidateSelection() {
        requestId++
        armed = false
        safety = false
        selection = null
    }
    fun inspect(x: Float? = null, y: Float? = null) {
        val view = resultPage ?: return
        if (!ready || error) return
        armed = false
        val ticket = ++requestId
        val token = revision
        view.pickLensResult(x, y,
            current = { ticket == requestId && token == revision && view === resultPage && ready && !error },
            show = { selection = it })
    }
    // Background checks read link targets only. Only the explicit picker can read
    // the selected image and its label. No JS bridge or automatic shop requests.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(resultPage, revision, error, lifecycle) {
        val browser = resultPage ?: return@LaunchedEffect
        if (error || !ready) return@LaunchedEffect
        val token = revision
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            browser.watchLensProducts { found ->
                if (token == revision && browser === resultPage && !error) {
                    if (matches.map { it.url } != found.map { it.url }) matches = found
                    checked = true
                    val page = browser.url ?: return@watchLensProducts
                    browser.evaluateJavascript(LensNavigation.OTHER_TAB) { raw ->
                        if (token != revision || browser !== resultPage || error || page != browser.url) return@evaluateJavascript
                        val values = runCatching { JSONArray(raw) }.getOrNull() ?: return@evaluateJavascript
                        val label = values.optString(0)
                        if (label == "Images" || label == "All") {
                            tab = LensNavigation.tab(page, values.optString(1))?.let { label to it }
                        }
                    }
                }
            }
        }
    }
    var page by remember { mutableStateOf<String?>(null) }
    val pick by rememberUpdatedState(onLink)
    LaunchedEffect(search) {
        if (search.submitted) return@LaunchedEffect
        page = withContext(Dispatchers.Default) {
            LensPage.upload(Base64.encodeToString(search.jpeg, Base64.NO_WRAP))
        }
        delay(35_000)
        if (!ready) error = true
    }
    var showAll by remember(revision, error, matches.size > 1) { mutableStateOf(false) }
    val displayedRevision = revision
    val select: (String) -> Unit = { url ->
        if (ready && !error && displayedRevision == revision && matches.any { it.url == url }) pick(url)
    }
    // Keep the original WebView mounted while the product list is open. Returning from
    // the list must never submit the cover again. Neither URLs nor matches are saveable.
    if (showAll && matches.size > 1) {
        Dialog(onDismissRequest = { showAll = false }, properties = DialogProperties(
            usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn,
        )) {
            Surface(Modifier.widthIn(max = 600.dp).fillMaxSize()) {
                LensMatchList(matches, select, back = { showAll = false })
            }
        }
    }
    if (safety && ready && !error) {
        val view = resultPage
        val refresh = view?.url?.let(LensPage::refreshSearch)
        LensSafetySettings(refresh != null, back = { safety = false }, refresh = {
            safety = false
            if (refresh != null && view === resultPage && displayedRevision == revision) view.loadUrl(refresh)
        })
    }
    selection?.takeIf { ready && !error }?.let { item ->
        val activePage = resultPage?.url
        LaunchedEffect(item) {
            val redirect = item.redirect ?: return@LaunchedEffect
            val url = withContext(Dispatchers.IO) { LensNavigation.resolve(redirect) }
            if (selection === item && displayedRevision == revision && activePage == resultPage?.url) {
                val sources = LensPage.sources(listOfNotNull(url).asSequence())
                val caption = sources.singleOrNull()?.let { LensCaption.title(item.caption, it.url) }.orEmpty()
                selection = LensSelection(sources, item.image, false, caption)
            }
        }
        LensSelectionDialog(item, pick = { url ->
            if (selection === item && displayedRevision == revision && item.sources.any { it.url == url }) {
                if (onCard != null && item.caption.isNotBlank()) onCard(url, item.caption) else pick(url)
            }
        }, useImage = { image ->
            if (selection === item && displayedRevision == revision && item.image === image) useImage(image)
        }, links = { inspect() }, dismiss = { invalidateSelection() })
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        val switch = tab
        LensResultControls(matches, checked, error, select, seeAll = { showAll = true },
            switchLabel = switch?.first.orEmpty(),
            switchPage = if (ready && !error && switch != null) ({
                if (displayedRevision == revision && ready && !error && switch == tab) {
                    invalidateSelection()
                    resultPage?.loadUrl(switch.second)
                }
            }) else null,
            external = external, close = close, armed = armed, actions = if (!ready || error) null else {
                { LensPickerActions(armed, arm = { requestId++; armed = !armed }, links = { inspect() },
                    settings = { invalidateSelection(); safety = true }) }
            })
        if (error) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(WorkspaceSpacing.card),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                Text("Lens couldn’t finish here", style = MaterialTheme.typography.titleLarge)
                Text("Close and search again, or use the Google app. In the app, open the matching page and share it to BCM Plus.")
            }
        } else {
            if (!ready) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (page != null) Box(Modifier.fillMaxWidth().weight(1f)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            configureLens()
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    if (!request.isForMainFrame) return false
                                    val route = LensPage.route(request.url.toString(), request.hasGesture() && ready)
                                    return when (route) {
                                        LensPage.Route.Search -> false
                                        LensPage.Route.Block -> true
                                        is LensPage.Route.Result -> { LensPage.landingPage(route.url)?.let(pick); true }
                                    }
                                }

                                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                                    invalidateSelection()
                                    revision++
                                    resultPage = null
                                    tab = null
                                    matches = emptyList()
                                    checked = false
                                    ready = false
                                }

                                override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                                    // Google can change tabs without loading a new document.
                                    if (ready && resultPage === view && LensPage.route(url, false) == LensPage.Route.Search) {
                                        invalidateSelection()
                                        tab = null
                                        matches = emptyList()
                                        checked = false
                                        revision++
                                    }
                                }

                                override fun onPageFinished(view: WebView, url: String) {
                                    if (LensPage.route(url, false) == LensPage.Route.Search) {
                                        ready = true
                                        resultPage = view
                                        revision++
                                        view.clearHistory()
                                    }
                                }

                                override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                                    error = true
                                    return true
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
                                    if (request.isForMainFrame) error = true
                                }

                                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                                    if (request.isForMainFrame && response.statusCode >= 400) error = true
                                }
                            }
                            search.submitted = true
                            loadDataWithBaseURL(LensPage.START, page!!, "text/html", "UTF-8", null)
                        }
                    },
                    onRelease = { view ->
                        if (resultPage === view) resultPage = null
                        view.destroy()
                    },
                )
                if (armed && ready) Box(Modifier.matchParentSize().pointerInput(revision) {
                    detectTapGestures { point ->
                        if (size.width > 0 && size.height > 0) inspect(
                            (point.x / size.width).coerceIn(0f, 1f), (point.y / size.height).coerceIn(0f, 1f))
                    }
                })
            }
        }
    }
}

/** Surface one direct match and an explicit route to every other match, without sideways scrolling. */
@Composable
internal fun LensResultControls(
    matches: List<LensPage.Match>,
    checked: Boolean,
    error: Boolean,
    pick: (String) -> Unit,
    seeAll: () -> Unit,
    external: () -> Unit,
    close: () -> Unit,
    armed: Boolean = false,
    switchLabel: String = "Images",
    switchPage: (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val stack = maxWidth < 376.dp * scale
        val showHint = maxHeight >= 400.dp * scale
        val limit = if (constraints.hasBoundedHeight) Modifier.heightIn(max = maxHeight * .65f) else Modifier
        Column(
            limit.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = WorkspaceSpacing.card, vertical = WorkspaceSpacing.nestedPanel),
            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
        ) {
            FlowRow(Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
                TextButton(onClick = close, modifier = Modifier.heightIn(min = 48.dp)) { Text("Close") }
                if (switchPage != null) {
                    TextButton(onClick = switchPage, modifier = Modifier.heightIn(min = 48.dp)) { Text(switchLabel) }
                }
                Box(if (switchPage == null) Modifier.weight(1f) else Modifier, contentAlignment = Alignment.CenterEnd) {
                    TextButton(onClick = external, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Use Google app", textAlign = TextAlign.Center)
                    }
                }
            }
            if (!error) {
                val first = matches.firstOrNull()
                actions?.invoke()
                if (first == null || showHint) {
                    Text(when {
                        armed -> "Tap the image you want to import."
                        actions != null && checked -> "Choose Pick result, then tap an image."
                        first != null -> "Tap a product to fill your record."
                        checked -> "Tap a result below to import its link."
                        else -> "Searching Google Lens for this cover…"
                    }, style = MaterialTheme.typography.bodyMedium)
                }
                if (first != null) {
                    val buttons: @Composable (Modifier, Modifier) -> Unit = { product, more ->
                        LensMatchButton(first, pick, product, enabled = !armed)
                        if (matches.size > 1) {
                            OutlinedButton(onClick = seeAll, enabled = !armed, modifier = more.heightIn(min = 52.dp),
                                contentPadding = PaddingValues(WorkspaceSpacing.content)) {
                                Text("See all (${matches.size})", textAlign = TextAlign.Center)
                            }
                        }
                    }
                    if (stack) {
                        buttons(Modifier.fillMaxWidth(), Modifier.fillMaxWidth())
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
                            verticalAlignment = Alignment.CenterVertically) {
                            buttons(Modifier.weight(1f), Modifier)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LensMatchButton(
    product: LensPage.Match,
    pick: (String) -> Unit,
    modifier: Modifier,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    enabled: Boolean = true,
) {
    Button(onClick = { pick(product.url) }, enabled = enabled, modifier = modifier.heightIn(min = 52.dp), colors = colors,
        shape = MaterialTheme.shapes.large, contentPadding = PaddingValues(WorkspaceSpacing.content)) {
        Text(product.label, Modifier.weight(1f), textAlign = TextAlign.Start)
        Spacer(Modifier.width(WorkspaceSpacing.content))
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
    }
}

@Composable
internal fun LensMatchList(matches: List<LensPage.Match>, pick: (String) -> Unit, back: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = WorkspaceSpacing.card)) {
        Row(Modifier.fillMaxWidth().padding(vertical = WorkspaceSpacing.nestedPanel),
            horizontalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Lens")
            }
            Text("${matches.size} product matches", Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium)
        }
        HorizontalDivider()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(vertical = WorkspaceSpacing.card),
            verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content)) {
            Text("Tap a product to fill your record.", style = MaterialTheme.typography.bodyMedium)
            for (product in matches) key(product.url) {
                LensMatchButton(product, pick, Modifier.fillMaxWidth(), ButtonDefaults.filledTonalButtonColors())
            }
        }
    }
}

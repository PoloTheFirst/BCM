// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.online

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bookcovermatcher.BridgeUi
import com.bookcovermatcher.CatalogueUi
import com.bookcovermatcher.OcrUi
import com.bookcovermatcher.OnlineSearchUi
import com.bookcovermatcher.ProductResultUi
import com.bookcovermatcher.ProviderState
import com.bookcovermatcher.ProviderStatusUi
import com.bookcovermatcher.withQuery
import com.bookcovermatcher.ToastKind
import com.bookcovermatcher.core.online.CatalogueLookup
import com.bookcovermatcher.core.online.ImageFingerprint
import com.bookcovermatcher.core.online.OnlineAggregator
import com.bookcovermatcher.core.online.OnlineFailure
import com.bookcovermatcher.core.online.ProductSearchDataSource
import com.bookcovermatcher.core.online.ProductSearchOutcome
import com.bookcovermatcher.core.online.ProductSearchResult
import com.bookcovermatcher.core.online.DistributionEdition
import com.bookcovermatcher.plugins.ActivePlatforms
import com.bookcovermatcher.plugins.platforms
import com.bookcovermatcher.core.online.ProviderCatalog
import com.bookcovermatcher.core.online.ProviderLinks
import com.bookcovermatcher.core.online.ProviderSpec
import com.bookcovermatcher.core.online.SearchLimits
import com.bookcovermatcher.core.online.SearchRouting
import com.bookcovermatcher.core.online.SessionCache
import com.bookcovermatcher.core.wishlist.ItemIdentity
import com.bookcovermatcher.core.wishlist.MatchType
import com.bookcovermatcher.withCoverFrom
import com.bookcovermatcher.core.online.ProviderCapabilities
import com.bookcovermatcher.ReverseImageUi
import com.bookcovermatcher.toUi
import com.bookcovermatcher.data.OnlineSearchPrefs
import com.bookcovermatcher.ocr.OcrEngineChoice
import com.bookcovermatcher.ocr.OcrEngines
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Runs the online-search feature and owns its UI state.
 *
 * Same shape as [com.bookcovermatcher.camera.CameraController](a plain class owned by
 * [com.bookcovermatcher.MainViewModel]) rather than a second ViewModel, because the two halves of
 * the app have to share one captured cover and one toast channel.
 *
 * Capture is local. Reading text, submitting a reviewed query and sharing an image
 * are independent actions. An OCR completion never mutates a query or starts a search.
 */
class OnlineSearchController internal constructor(
    context: Context,
    private val scope: CoroutineScope,
    private val prefs: OnlineSearchPrefs = OnlineSearchPrefs(context),
    private val bridge: OcrTextSource = OcrEngines.create(context),
    private val covers: CoverImageLoader = CoverImageLoader(),
    private val activeGroups: () -> List<ActivePlatforms> = { emptyList() },
    private val onMessage: (String, ToastKind) -> Unit = { _, _ -> },
) {
    private fun effectiveSelection(groups: List<ActivePlatforms> = activeGroups()): Set<String> {
        val legacySelection = prefs.selectedProviders
        return groups.flatMap { activation ->
            val entries = activation.group.entries
            entries.filter { entry ->
                entry.selectable && prefs.isProviderSelected(entry.id, entries.size == 1 || entry.id in legacySelection)
            }
        }.mapTo(mutableSetOf()) { it.id }
    }

    /** Reuse the active adapter only while its group, platform and online access are all enabled. */
    internal fun selectedRecordSource(id: String): ProductSearchDataSource? {
        if (!_ui.value.enabled || id !in effectiveSelection()) return null
        if (ProviderCapabilities.isSecondary(id) && !prefs.secondarySources) return null
        return activeSources().firstOrNull { specFor(it)?.id == id }
    }

    private fun activeSources() = activeGroups().flatMap { it.sources }
    private var searchSources = emptyList<ProductSearchDataSource>()

    fun canOpenPlatform(url: String): Boolean = activeGroups().platforms().any {
        ProviderLinks.canOpen(it, _ui.value.query, url)
    }

    /** Revoke the previous activation even if another instance of the same group is already active. */
    fun refreshCataloguePlugins() {
        val activation = activeReverseGroup()
        if (activation !== discoveryActivation) {
            discovery?.close()
            discoveryActivation = activation
            discovery = newDiscovery(activation)
        }
        val active = activeSources()
        val removed = searchSources.filterNot { it in active }.map { it.name }.toSet()
        val invalid = removed.isNotEmpty()
        if (invalid) {
            if (_ui.value.catalogue is CatalogueUi.Running) job?.cancel()
            searchSources = searchSources.filter { it in active }
        }
        session.clearEntries()
        val selection = effectiveSelection()
        _ui.update { state ->
            val current = state.catalogue
            val catalogue = when {
                !invalid -> current
                current is CatalogueUi.Found -> {
                    val remaining = current.items.filterNot { it.provider in removed }
                    if (remaining.isEmpty()) CatalogueUi.Idle else current.copy(
                        items = remaining,
                        source = remaining.map { it.source }.distinct().joinToString(" + "),
                        totalAvailable = null,
                        note = null,
                    )
                }
                else -> CatalogueUi.Idle
            }
            val previousRows = state.providers.associateBy { it.id }
            val providers = providerStatuses(state.query, selection).map { row ->
                val old = previousRows[row.id]
                if (old != null && row.name !in removed && row.selected == old.selected && (!invalid || old.state != ProviderState.SEARCHING)) old else row
            }
            state.copy(selectedProviders = selection, providers = providers, catalogue = catalogue)
        }
    }

    private val _ui = MutableStateFlow(
        OnlineSearchUi(
            enabled = prefs.enabled,
            ocrLanguage = prefs.ocrLanguage,
            targetLanguage = prefs.targetLanguage,
            ocrEngine = prefs.ocrEngine,
            selectedProviders = effectiveSelection(),
            resultLimit = prefs.resultLimit,
            providers = providerStatuses(query = "", selected = effectiveSelection()),
            reverse = ReverseImageUi(secondarySources = prefs.secondarySources),
        ),
    )
    val ui: StateFlow<OnlineSearchUi> = _ui.asStateFlow()

    /** The captured cover, JPEG-encoded and ready to hand to the OCR bridge. */
    private var capture: ByteArray? = null
    private fun activeReverseGroup() = activeGroups().firstOrNull { it.group.reverseSources != null }
    private val newDiscovery = { group: ActivePlatforms? ->
        createDiscovery(context, scope, prefs, _ui, { capture }, onMessage, group) { activeReverseGroup() === group }
    }
    private var discoveryActivation = activeReverseGroup()
    // A cold share can render before the reverse plugin has been activated. Its activation
    // may leave every other search field unchanged, so observe this reference independently.
    internal var discovery by mutableStateOf(newDiscovery(discoveryActivation))
        private set
    private var job: Job? = null
    private var coverJob: Job? = null

    private fun stopCovers() {
        coverJob?.cancel()
        coverJob = null
    }

    private fun invalidateSession() {
        stopCovers()
        session.invalidate()
    }

    private var bridgeChecked = false

    /**
     * Results of the current capture, in memory only, keyed by the SHA-256 of the cover JPEG.
     * Selecting another cover drops the previous results: a card on screen must never belong to a
     * cover the user is no longer looking at. Nothing here can touch the wishlist store.
     */
    private val session = SessionCache<CachedSearch>()

    private class CachedSearch(
        val query: String,
        /** The maximum the user asked for; a 5-result answer must not satisfy a 20-result request. */
        val limit: Int,
        /** Which platforms were selected when this answer was produced. */
        val selectionKey: String,
        val sources: List<ProductSearchDataSource>,
        val results: List<ProductSearchResult>,
        val totalAvailable: Int?,
        val source: String,
        val note: String?,
        /** The per-provider outcome of the search that produced these results. */
        val providers: List<ProviderStatusUi>,
    )

    /**
     * The provider rows for [query] under [selected].
     *
     * Four honest states, all drawn:
     *  * a browser-only platform is always [ProviderState.MANUAL] — it is never queried, so its row can
     *    never claim a result, whether or not it is selected;
     *  * an unselected platform is [ProviderState.SKIPPED] — not queried, and it must not look like an
     *    empty successful search;
     *  * a selected automated platform is [ProviderState.SEARCHING] during a search, then whatever
     *    [automated] says it actually returned;
     *  * otherwise it is [ProviderState.READY] with its own note.
     */
    private fun providerStatuses(
        query: String,
        selected: Set<String>,
        automated: Map<String, Pair<ProviderState, String>> = emptyMap(),
        searching: Boolean = false,
        secondaryOn: Boolean = prefs.secondarySources,
    ): List<ProviderStatusUi> = activeGroups().platforms().map { spec ->
        val manual = !spec.selectable
        val isSelected = spec.selectable && spec.id in selected
        val switchedOff = isSelected && !secondaryOn && ProviderCapabilities.isSecondary(spec.id)
        val (state, detail) = when {
            manual -> ProviderState.MANUAL to spec.note
            switchedOff -> ProviderState.SKIPPED to "General-book sources are switched off; it is not queried."
            !isSelected -> ProviderState.SKIPPED to "Not selected for this search."
            (searching || automated.isNotEmpty()) && CatalogueLookup(query).requestFor(spec) == null ->
                ProviderState.SKIPPED to "This source does not accept that search."
            searching -> ProviderState.SEARCHING to "Searching\u2026"
            else -> automated[spec.id] ?: (ProviderState.READY to spec.note)
        }
        ProviderStatusUi(
            id = spec.id,
            name = spec.name,
            host = spec.host,
            manual = manual,
            selected = isSelected,
            state = state,
            detail = detail,
            // Every platform with a verified public page gets a link, selected or not; the link is
            // built and validated by ProviderLinks. A provider with no verified page has none.
            searchUrl = if (spec.hasLink) runCatching { spec.searchUrl(query) }.getOrNull() else null,
        )
    }

    /** The registry row a live source belongs to, matched by the provider name the source reports. */
    private fun specFor(source: ProductSearchDataSource): ProviderSpec? =
        ProviderCatalog.ALL.firstOrNull { it.name.equals(source.name, ignoreCase = true) }

    // =========================================================================================
    // Settings
    // =========================================================================================

    fun openCoverTools() = _ui.update { it.copy(coverToolsRequest = it.coverToolsRequest + 1) }

    fun setEnabled(on: Boolean) {
        if (on == _ui.value.enabled) return
        job?.cancel()
        invalidateSession()
        prefs.enabled = on
        _ui.update {
            it.copy(
                enabled = on,
                ocr = OcrUi.Idle,
                catalogue = CatalogueUi.Idle,
                query = "",
                // A disabled feature has searched nothing: every row goes back to its resting state.
                providers = providerStatuses(query = "", selected = effectiveSelection()),
            )
        }
        if (!on) {
            discovery?.reset("Online search is off.")
        }
    }

    /** "Clear session cache": temporary results only, never a bookmark, item or membership. */
    fun clearSession() {
        invalidateSession()
        discovery?.reset()
        _ui.update {
            it.copy(
                catalogue = CatalogueUi.Idle,
                providers = providerStatuses(query = it.query, selected = it.selectedProviders),
            )
        }
        onMessage(SessionCacheMessages.CLEARED, ToastKind.INFO)
    }

    // =========================================================================================
    // Reverse-image discovery — SauceNAO first, IQDB second
    // =========================================================================================

    // OCR shares the capture token with catalogue searches. Invalidate only general-book work
    // so a settings change cannot strand an OCR read or discard a shop result in the same batch.
    @Volatile private var bookRevision = 0L
    private val bookSources = ProviderCapabilities.secondaryProviders().map { it.name.lowercase() }.toSet()

    private fun bookRevoked(source: String, revision: Long): Boolean =
        source.lowercase() in bookSources && (revision != bookRevision || !prefs.secondarySources)

    fun setSecondarySources(on: Boolean) {
        if (!DistributionEdition.catalogueEnabled || _ui.value.reverse.secondarySources == on) return
        bookRevision++
        prefs.secondarySources = on
        val current = _ui.value
        val stopSearch = !on && current.catalogue is CatalogueUi.Running && current.providers.none {
            it.state == ProviderState.SEARCHING && !ProviderCapabilities.isSecondary(it.id)
        }
        if (stopSearch) {
            job?.cancel()
            job = null
        }
        _ui.update { state ->
            val previous = state.providers.associateBy { it.id }
            val providers = providerStatuses(state.query, effectiveSelection(), secondaryOn = on).map { row ->
                if (ProviderCapabilities.isSecondary(row.id)) row else previous[row.id] ?: row
            }
            val found = state.catalogue
            val catalogue = when {
                stopSearch || (on && found is CatalogueUi.SwitchedOff) -> CatalogueUi.Idle
                on || found !is CatalogueUi.Found -> found
                else -> {
                    val remaining = found.items.filterNot { it.provider.lowercase() in bookSources }
                    when {
                        remaining.isEmpty() -> CatalogueUi.Idle
                        remaining.size == found.items.size -> found
                        else -> found.copy(
                            items = remaining, totalAvailable = null, note = null,
                            source = remaining.map { it.source }.distinct().joinToString(" + "),
                        )
                    }
                }
            }
            state.copy(reverse = state.reverse.copy(secondarySources = on), providers = providers, catalogue = catalogue)
        }
        onMessage(
            if (on) {
                "Open Library and Google Books take part in searches again."
            } else {
                "Open Library and Google Books are switched off and will not be queried."
            },
            ToastKind.INFO,
        )
    }

    /**
     * Selects or deselects one platform for the **next** search. Never starts a search itself.
     *
     * A running search belongs to the previous selection, so it is cancelled and its cache entry is
     * dropped: a late answer must not be shown as if it came from the new set of platforms.
     */
    fun toggleProvider(id: String) {
        if (!DistributionEdition.catalogueEnabled) return
        val group = activeGroups().firstOrNull { active -> active.group.entries.any { it.id == id } } ?: return
        val spec = group.group.entries.first { it.id == id }
        // Browser-only cards are deliberately not selectable: they have no in-app search to enable.
        if (!spec.selectable) {
            onMessage(
                "${spec.name} is browser-only \u2014 use its Open \u2197 button; it is never searched in the app.",
                ToastKind.INFO,
            )
            return
        }
        val current = effectiveSelection()
        val next = SearchRouting.toggle(current, id)
        if (next == current) return
        prefs.setProviderSelected(id, id in next)

        val wasRunning = _ui.value.catalogue is CatalogueUi.Running
        if (wasRunning) {
            job?.cancel()
            job = null
        }
        invalidateSession()
        _ui.update {
            it.copy(
                selectedProviders = next,
                catalogue = if (it.catalogue is CatalogueUi.Running) CatalogueUi.Idle else it.catalogue,
                providers = providerStatuses(query = it.query, selected = next),
            )
        }
        val message = if (spec.id in next) "${spec.name} selected." else "${spec.name} deselected."
        onMessage(message, ToastKind.INFO)
    }

    /**
     * Sets the maximum number of online results for the **next** search and persists it.
     *
     * The value is validated by [SearchLimits] (an unknown value becomes the default) and only affects
     * the online list; the offline comparison keeps `Config.TOP_MATCHES`. The cached answer for the
     * current cover is dropped because it was produced for a different maximum.
     */
    fun setResultLimit(value: Int) {
        val sanitized = SearchLimits.sanitize(value)
        if (sanitized == prefs.resultLimit) return
        prefs.resultLimit = sanitized

        val wasRunning = _ui.value.catalogue is CatalogueUi.Running
        if (wasRunning) {
            job?.cancel()
            job = null
        }
        invalidateSession()
        _ui.update {
            it.copy(
                resultLimit = sanitized,
                catalogue = if (it.catalogue is CatalogueUi.Running) CatalogueUi.Idle else it.catalogue,
            )
        }
        onMessage("Up to $sanitized online result(s) per search.", ToastKind.INFO)
    }

    fun setOcrLanguage(code: String) {
        prefs.ocrLanguage = code
        _ui.update { it.copy(ocrLanguage = prefs.ocrLanguage) }
    }

    fun setTargetLanguage(code: String) {
        prefs.targetLanguage = code
        _ui.update { it.copy(targetLanguage = prefs.targetLanguage) }
    }

    /**
     * Selects the OCR engine for READ THE COVER.
     *
     * The choice is persisted, validated by [OcrEngineChoice], and announced in the log with the
     * identifier that will be stored — which is how a device log can be tied to a selection. The
     * availability line describes the *selected* engine, so it is re-checked instead of being left to
     * describe the engine that was used a moment ago.
     */
    fun selectOcrEngine(engine: String) {
        if (_ui.value.ocr is OcrUi.Running) return
        val choice = OcrEngineChoice.fromId(engine)
        prefs.ocrEngine = choice.id
        OnlineSearchLog.ocrEngineSelection(choice.id, choice.label)
        _ui.update { it.copy(ocrEngine = prefs.ocrEngine, bridge = BridgeUi.Checking) }
        bridgeChecked = false
        checkBridge()
    }

    /**
     * The text field's only writer, and the **source of truth** for every browser-only link.
     *
     * The cards' `Open ↗` targets are rebuilt for [text] on each edit, so typing a title and opening
     * Melonbooks/Suruga-ya/Toranoana… never requires a dummy in-app search first. Nothing is launched
     * here and no provider is contacted: a search still starts only from [search]. The rows keep the
     * states/details of the last search that actually ran, so an edit never fakes a result.
     */
    fun setQuery(text: String) = _ui.update {
        it.copy(query = text, providers = it.providers.withQuery(text))
    }

    /** Called by the main screen when the panel becomes visible for the first time. */
    fun checkBridge() {
        if (bridgeChecked || (!_ui.value.enabled && !OcrEngineChoice.fromId(_ui.value.ocrEngine).isPaddle)) return
        bridgeChecked = true
        // Resolve the engine this check is for: a slow availability call must not be labelled with a
        // different engine's name if the user switches while it runs.
        val engine = OcrEngineChoice.fromId(_ui.value.ocrEngine)
        scope.launch(Dispatchers.IO) {
            val status = try {
                val a = bridge.availability()
                if (a is OcrAvailability.Ready) {
                    BridgeUi.Ready(a.libraryName, a.libraryVersion)
                } else {
                    BridgeUi.Unavailable(
                        (a as? OcrAvailability.Unavailable)?.reason ?: "${engine.shortLabel} is unavailable.",
                    )
                }
            } catch (t: Throwable) {
                BridgeUi.Unavailable(t.message ?: t.javaClass.simpleName)
            }
            OnlineSearchLog.ocrEngineResult(
                engine.id,
                "availability " + when (status) {
                    is BridgeUi.Ready -> "ready ${status.library} ${status.version}"
                    is BridgeUi.Unavailable -> "unavailable"
                    BridgeUi.Checking -> "checking"
                },
            )
            _ui.update { if (it.ocrEngine == engine.id) it.copy(bridge = status) else it }
        }
    }


    // =========================================================================================
    // Step 1 — OCR of the captured cover
    // =========================================================================================

    /** Stage only. No OCR, catalogue request or share is authorized by a capture. */
    fun discardCapture() {
        job?.cancel()
        invalidateSession()
        capture = null
        discovery?.reset()
        _ui.update {
            it.copy(
                coverRevision = it.coverRevision + 1, ocr = OcrUi.Idle, catalogue = CatalogueUi.Idle,
                query = "", providers = providerStatuses(query = "", selected = it.selectedProviders),
            )
        }
    }

    fun onCapture(jpegBytes: ByteArray) {
        if (capture?.contentEquals(jpegBytes) == true) return
        job?.cancel()
        invalidateSession()
        capture = jpegBytes
        session.select(ImageFingerprint.of(jpegBytes))
        discovery?.reset()
        _ui.update {
            it.copy(
                coverRevision = it.coverRevision + 1,
                ocr = OcrUi.Idle, catalogue = CatalogueUi.Idle, query = "",
                providers = providerStatuses(query = "", selected = it.selectedProviders),
            )
        }
    }

    /** "Read the cover text" / the retry button on a failed OCR pass. */
    fun readCover() {
        val bytes = capture
        if (bytes == null) {
            onMessage("Scan a book cover first.", ToastKind.ERR)
            return
        }
        if (!_ui.value.enabled && !OcrEngineChoice.fromId(_ui.value.ocrEngine).isPaddle) {
            onMessage("Turn online search on first.", ToastKind.INFO)
            return
        }
        if (_ui.value.isBusy) {
            onMessage("Still working — tap Cancel to stop.", ToastKind.INFO)
            return
        }

        // The engine is fixed for the whole request: if the user switches while it runs, this request
        // is still reported as — and labelled with — the engine it actually used. A later request
        // picks up the new selection, because `bridge` re-reads the preference when it is next called.
        val engine = OcrEngineChoice.fromId(_ui.value.ocrEngine)
        OnlineSearchLog.ocrEngineRequest(engine.id, engine.label, bytes.size)

        job?.cancel()
        val token = session.token()
        val options = _ui.value
        _ui.update { it.copy(ocr = OcrUi.Running("Reading the cover with ${engine.shortLabel}…")) }
        job = scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    // Bind the tap to its chosen engine even if the preference changes before IO starts.
                    val reader = (bridge as? com.bookcovermatcher.ocr.SwitchingOcrTextSource)
                        ?.delegate(engine.id) ?: bridge
                    reader.recognise(bytes, options.ocrLanguage, options.targetLanguage, OCR_TIMEOUT_SECONDS)
                }
            }
            // An OCR call already inside Python or ONNX cannot be preempted; its answer is ignored
            // when another cover has been selected in the meantime, which is what the token checks.
            result.fold(
                onSuccess = { text ->
                    OnlineSearchLog.ocrEngineResult(engine.id, "ok blocks=${text.blockCount} library=${text.libraryVersion}")
                    if (session.isCurrent(token)) applyOcrText(text, engine)
                },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    OnlineSearchLog.ocrEngineResult(engine.id, "failed")
                    if (session.isCurrent(token)) reportOcrFailure(e)
                },
            )
        }
    }

    /**
     * One toast per failure **category**, so the message names the thing that actually went
     * wrong. The full reason and the Python traceback are already in the panel and the log; the
     * toast stays short enough to read while the phone is still pointed at a shelf.
     *
     * [OcrFailure.INTERNAL] is the only case that still says "Could not read the cover", and it
     * is now genuinely the unexpected case rather than the catch-all it used to be.
     */
    private fun reportOcrFailure(e: Throwable) {
        val ocr = e as? OcrException
        val category = ocr?.failure ?: OcrFailure.INTERNAL
        val shown = ocr?.message ?: e.message ?: OcrErrorMessages.detail(OcrFailure.INTERNAL)
        if (ocr == null) OnlineSearchLog.ocrFailed(0, e)
        // No fallback: the selected engine's own failure is what the user sees, so switching engines
        // stays an explicit choice rather than something the app does behind their back.
        _ui.update { it.copy(ocr = OcrUi.Failed(shown)) }
        onMessage(OcrErrorMessages.brief(category), ToastKind.ERR)
    }

    private fun applyOcrText(text: OcrText, engine: OcrEngineChoice) {
        val read = if (text.isEmpty) OcrUi.NoText(text.libraryVersion, engine.shortLabel)
        else OcrUi.Done(
            text = text.text, language = text.detectedLanguage,
            translatedText = text.translatedText?.takeIf { it.isNotBlank() && it != text.text },
            libraryVersion = text.libraryVersion, engine = engine.shortLabel,
        )
        _ui.update { it.copy(ocr = read) }
    }

    // Step 2 - catalogue (product) search
    // =========================================================================================

    /**
     * Search with the query the reader reviewed.
     *
     * Routing is decided by the user's selection ([SearchRouting]) and the configured maximum
     * ([SearchLimits]):
     *  * only selected **automated** platforms are queried, each with its own capped limit;
     *  * selected **browser-only** platforms are never queried — if they are the only thing selected,
     *    no request is made at all and the panel says where those results can be seen;
     *  * an empty selection searches nothing (and says so) rather than silently querying defaults.
     */
    fun search(query: String = _ui.value.query) {
        if (!DistributionEdition.catalogueEnabled) return
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            onMessage("Nothing to search for - read the cover or type a title.", ToastKind.ERR)
            return
        }
        if (!_ui.value.enabled) {
            onMessage("Turn online search on first.", ToastKind.INFO)
            return
        }
        if (_ui.value.isBusy) return
        // The same capture can be searched repeatedly without changing the session token.
        stopCovers()

        val groups = activeGroups()
        val selection = effectiveSelection(groups)
        val limit = SearchLimits.sanitize(prefs.resultLimit)
        val revision = bookRevision
        val selectionKey = SearchRouting.key(selection) + "/" + revision
        val secondaryOn = prefs.secondarySources
        // A switched-off secondary source is filtered out **before** any request, so it can never be reported
        // as having been searched.
        val automatedSpecs = SearchRouting.automated(selection)
            .filter { secondaryOn || !ProviderCapabilities.isSecondary(it.id) }

        val lookup = CatalogueLookup(trimmed)
        val requests = automatedSpecs.mapNotNull { spec ->
            lookup.requestFor(spec)?.let { spec.id to it }
        }.toMap()
        val sources = groups.flatMap { it.sources }.filter { specFor(it)?.id in requests }
        if (sources.isEmpty()) {
            invalidateSession()
            val switchedOffOnly = automatedSpecs.isEmpty() && SearchRouting.automated(selection).isNotEmpty()
            val browserTarget = groups.platforms().firstOrNull { spec ->
                !spec.selectable && runCatching { lookup.browserItem(spec) != null }.getOrDefault(false)
            }
            val message = when {
                browserTarget != null -> "Use ${browserTarget.name} in the browser shortcuts to open this item."
                lookup.address -> "Use a supported product link, or type a title instead."
                switchedOffOnly -> "General books are off. Enable them or select a different catalogue."
                automatedSpecs.isEmpty() -> "Select an in-app catalogue or open a browser shortcut."
                else -> "No selected catalogue accepts this search. Check the ID or try a title."
            }
            val skipped = automatedSpecs.associate { it.id to (ProviderState.SKIPPED to message) }
            _ui.update {
                it.copy(
                    query = trimmed,
                    catalogue = if (switchedOffOnly) CatalogueUi.SwitchedOff(message) else CatalogueUi.BrowserOnly(message),
                    selectedProviders = selection,
                    resultLimit = limit,
                    providers = providerStatuses(trimmed, selection, skipped, secondaryOn = secondaryOn),
                )
            }
            onMessage(message, ToastKind.INFO)
            return
        }

        searchSources = sources

        val fingerprint = capture?.let { ImageFingerprint.of(it) }
        if (fingerprint != null) {
            val cached = session.cached(fingerprint)
            // Same cover, same query, same platforms, same maximum: only then is the answer reused.
            if (cached != null &&
                cached.note == null && cached.query == trimmed &&
                cached.limit == limit &&
                cached.selectionKey == selectionKey && cached.sources == sources
            ) {
                applyResults(
                    results = cached.results,
                    query = cached.query,
                    totalAvailable = cached.totalAvailable,
                    fingerprint = fingerprint,
                    fromCache = true,
                    source = cached.source,
                    note = cached.note,
                    providers = cached.providers.withQuery(trimmed),
                    limit = cached.limit,
                    selectionKey = cached.selectionKey,
                )
                return
            }
        }

        _ui.update {
            it.copy(
                query = trimmed,
                catalogue = CatalogueUi.Running(trimmed),
                selectedProviders = selection,
                resultLimit = limit,
                providers = providerStatuses(query = trimmed, selected = selection, searching = true)
                    .withQuery(trimmed),
            )
        }
        val token = session.token()
        job = scope.launch {
            // Providers run concurrently: a slow shop must not delay a fast catalogue, and one
            // provider's timeout must not cancel the others. Each call gets its own deadline and
            // its own capped limit.
            val outcomes = withContext(Dispatchers.IO) {
                coroutineScope {
                    sources.map { source ->
                        async {
                            if (bookRevoked(source.name, revision)) return@async null
                            if (source !in activeSources()) throw kotlinx.coroutines.CancellationException()
                            val ask = SearchLimits.forProvider(limit, source.maxResults)
                            val terms = requests.getValue(requireNotNull(specFor(source)).id)
                            source to runCatching {
                                withTimeout(PROVIDER_TIMEOUT_MS) { source.search(terms, ask) }
                            }
                        }
                    }.awaitAll().filterNotNull()
                }
            }
            if (!session.isCurrent(token) || !activeSources().containsAll(sources)) return@launch
            // Blocking provider calls may finish after the switch is off, even after a rapid
            // off/on cycle. Exclude those replies before ranking, counting and fetching covers.
            val visible = outcomes.filterNot { bookRevoked(it.first.name, revision) }
            if (visible.isEmpty() && revision != bookRevision) {
                _ui.update { it.copy(catalogue = CatalogueUi.Idle) }
                return@launch
            }
            applyOutcomes(
                query = trimmed,
                outcomes = visible,
                fingerprint = fingerprint,
                limit = limit,
                selectionKey = selectionKey,
            )
        }
    }

    /**
     * Merges every provider that answered. One failing provider does not hide another's results: the
     * failure is reported in the panel note, in that provider's own status row and in the toast, and
     * only a total failure becomes [CatalogueUi.Failed].
     *
     * The per-provider rows are the honest record of the search: a provider that answered with
     * results, one that answered with nothing, one that failed, one that was not selected and one that
     * can only be used in a browser are five different states, and the UI shows all five.
     *
     * Deduplication happens inside [OnlineAggregator.merge] before [limit] is applied, so the final
     * count is the number of real, distinct cards the panel draws.
     */
    private fun applyOutcomes(
        query: String,
        outcomes: List<Pair<ProductSearchDataSource, Result<ProductSearchOutcome>>>,
        fingerprint: String?,
        limit: Int,
        selectionKey: String,
    ) {
        val found = ArrayList<ProductSearchResult>()
        val answered = ArrayList<String>()
        val failures = ArrayList<String>()
        val perProvider = LinkedHashMap<String, Pair<ProviderState, String>>()
        var total: Int? = null
        var totalCount = 0

        outcomes.forEach { (source, attempt) ->
            val outcome = attempt.getOrElse { error ->
                val timedOut = error is kotlinx.coroutines.TimeoutCancellationException
                ProductSearchOutcome.Failed(
                    if (timedOut) OnlineFailure.TIMEOUT else OnlineFailure.INTERNAL,
                    if (timedOut) {
                        "no answer within ${PROVIDER_TIMEOUT_MS / 1000} s"
                    } else {
                        error.message ?: error.javaClass.simpleName
                    },
                )
            }
            val spec = specFor(source)
            val id = spec?.id ?: source.name.lowercase()
            when (outcome) {
                is ProductSearchOutcome.Found -> {
                    found += outcome.results
                    answered += source.name
                    // The row reports what this provider returned, not what survived merging: a
                    // provider whose items were all duplicates still answered.
                    perProvider[id] = ProviderState.RESULTS to "${outcome.results.size} result(s)"
                    outcome.totalAvailable?.let {
                        total = (total ?: 0) + it
                        totalCount++
                    }
                }
                is ProductSearchOutcome.Empty -> {
                    answered += source.name
                    perProvider[id] = ProviderState.EMPTY to "no match"
                }
                is ProductSearchOutcome.Failed -> {
                    val why = messageFor(outcome.failure)
                    failures += "${source.name}: $why"
                    perProvider[id] = if (outcome.failure == OnlineFailure.BLOCKED) {
                        ProviderState.BLOCKED to why
                    } else {
                        ProviderState.FAILED to why
                    }
                }
            }
        }

        // The rows report this search's outcome, but their Open links follow the text field: the user
        // may have typed something else while this search was running, and a late answer must never
        // drag the browser links back to the query that produced it.
        val providers = providerStatuses(query, effectiveSelection(), perProvider).withQuery(_ui.value.query)
        val sourceLabel = answered.distinct().joinToString(" + ")
            .ifEmpty { outcomes.joinToString(" + ") { it.first.name } }
        if (answered.isEmpty() && found.isEmpty()) {
            val reason = failures.joinToString("; ").ifEmpty { "No provider answered." }
            _ui.update { it.copy(catalogue = CatalogueUi.Failed(reason), providers = providers) }
            onMessage("Catalogue search failed.", ToastKind.ERR)
            return
        }

        val merged = CatalogueLookup(query).rank(found, limit)
        val note = failures.takeIf { it.isNotEmpty() }?.joinToString("; ")
        if (merged.isEmpty()) {
            _ui.update {
                it.copy(catalogue = CatalogueUi.Empty(query, sourceLabel, note), providers = providers)
            }
            onMessage("No match in $sourceLabel.", ToastKind.INFO)
            return
        }
        applyResults(
            results = merged,
            query = query,
            totalAvailable = total.takeIf { totalCount == 1 && answered.size == 1 },
            fingerprint = fingerprint,
            fromCache = false,
            source = sourceLabel,
            note = note,
            providers = providers,
            limit = limit,
            selectionKey = selectionKey,
        )
    }

    /** Draws [results], which is exactly the list the "N results" message counts. */
    private fun applyResults(
        results: List<ProductSearchResult>,
        query: String,
        totalAvailable: Int?,
        fingerprint: String?,
        fromCache: Boolean,
        source: String,
        note: String?,
        providers: List<ProviderStatusUi>,
        limit: Int,
        selectionKey: String,
    ) {
        if (fingerprint != null && !fromCache) {
            session.store(
                fingerprint,
                CachedSearch(query, limit, selectionKey, searchSources, results, totalAvailable, source, note, providers),
            )
        }
        _ui.update {
            it.copy(
                catalogue = CatalogueUi.Found(
                    query = query,
                    items = results.map { r -> r.toUi(null) },
                    totalAvailable = totalAvailable,
                    source = source,
                    note = note,
                ),
                providers = providers,
                resultLimit = limit,
            )
        }
        // Capture the generation after session.store, for both fresh and cached results.
        loadCovers(results, session.token())
        val suffix = if (fromCache) " (cached for this cover)" else ""
        onMessage("${results.size} result(s) from $source$suffix.", ToastKind.OK)
    }


    /** Covers arrive after the text, one at a time, so the list is readable immediately. */
    private fun loadCovers(results: List<ProductSearchResult>, token: Long) {
        val published = _ui.value.catalogue as? CatalogueUi.Found ?: return
        val revision = bookRevision
        val sources = searchSources.associateBy { it.name }
        fun revoked(item: ProductSearchResult) =
            bookRevoked(item.source, revision) || sources[item.source] !in activeSources()
        coverJob = scope.launch {
            for (item in results) {
                if (!isActive || !session.isCurrent(token)) return@launch
                if (revoked(item)) continue
                val bytes = withContext(Dispatchers.IO) {
                    if (revoked(item)) null
                    else runCatching { covers.load(item.coverUrl) }.getOrNull()
                }
                    ?: continue
                if (!isActive || !session.isCurrent(token)) return@launch
                if (revoked(item)) continue
                _ui.update { state ->
                    val current = state.catalogue as? CatalogueUi.Found ?: return@update state
                    val updated = current.withCoverFrom(published, item, bytes)
                    if (updated === current) state else state.copy(catalogue = updated)
                }
            }
        }
    }

    private fun ProductSearchResult.toUi(coverJpeg: ByteArray?) = ProductResultUi(
        id = id,
        key = OnlineAggregator.itemKey(this),
        title = title,
        authors = authorLine,
        circle = circle,
        artistNames = authors,
        meta = metaLine,
        languages = languages.joinToString(", "),
        coverJpeg = coverJpeg,
        detailUrl = detailUrl,
        source = source,
        provider = source,
        sourceDomain = ItemIdentity.domainOf(detailUrl),
        identifier = identifier ?: id,
        isbns = isbns,
        description = description,
        price = priceText,
        publisher = publishers.joinToString().ifBlank { null },
        availability = null,
        matchType = matchTypeLabel(),
    )

    /**
     * The honest label for how this result was found. Open Library is searched with the text the OCR
     * read off the cover, so it is a text match — never a visual one.
     */
    private fun ProductSearchResult.matchTypeLabel(): String = when (OnlineAggregator.matchTypeOf(this)) {
        MatchType.TEXT_QUERY -> "Text match"
        MatchType.VISUAL -> "Visual match"
        MatchType.WORKBOOK -> "Workbook match"
        MatchType.MANUAL -> "Manual"
    }

    private fun messageFor(failure: OnlineFailure): String = when (failure) {
        OnlineFailure.OFFLINE -> "No connection. Try again when online."
        OnlineFailure.TIMEOUT -> "Timed out. Try again or open in a browser."
        OnlineFailure.RATE_LIMITED -> "Request limit reached. Try again later."
        OnlineFailure.SERVER_ERROR -> "Service unavailable. Try again later."
        OnlineFailure.BAD_RESPONSE -> "Unreadable results. Open in a browser."
        OnlineFailure.BLOCKED -> "Access blocked. Open in a browser."
        OnlineFailure.NOT_CONFIGURED -> "Enable this catalogue in Plugins."
        OnlineFailure.INTERNAL -> "Search failed. Try again or open in a browser."
    }

    // =========================================================================================

    fun cancel() {
        stopCovers()
        job?.cancel()
        job = null
        _ui.update {
            it.copy(
                ocr = if (it.ocr is OcrUi.Running) OcrUi.Idle else it.ocr,
                catalogue = if (it.catalogue is CatalogueUi.Running) CatalogueUi.Idle else it.catalogue,
            )
        }
        onMessage("Online search cancelled.", ToastKind.INFO)
    }

    /** Called from `MainViewModel.onCleared()`. The Python interpreter itself is process-wide. */
    fun shutdown() {
        stopCovers()
        job?.cancel()
        job = null
        discovery?.close()
    }

    private companion object {
        /** Generous: the first Lens call of a session also pays for TLS setup. */
        const val OCR_TIMEOUT_SECONDS = 60

        /**
         * One provider's budget for one search. Providers run concurrently, so this is also the
         * worst case a user waits when a shop is slow: a hung provider is dropped, the others are
         * kept, and its row says it timed out.
         */
        const val PROVIDER_TIMEOUT_MS = 20_000L
    }
}


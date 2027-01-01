// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher

import android.app.Activity
import com.bookcovermatcher.core.online.DistributionPolicy
import com.bookcovermatcher.data.googledrive.GoogleDriveImportOutcome
import com.bookcovermatcher.data.googledrive.GoogleDriveSession
import com.bookcovermatcher.data.googledrive.GoogleDriveSource
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import com.bookcovermatcher.data.OnlineSearchPrefs
import com.bookcovermatcher.plugins.ActivePlatforms
import com.bookcovermatcher.plugins.editionCatalogue
import com.bookcovermatcher.plugins.initialPluginSelection
import com.bookcovermatcher.plugins.editionPlugins
import com.bookcovermatcher.plugins.PluginManager
import com.bookcovermatcher.plugins.bundledPlugins
import com.bookcovermatcher.plugins.PluginSettings
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bookcovermatcher.camera.AutoScanSink
import com.bookcovermatcher.camera.CameraController
import com.bookcovermatcher.core.Config
import com.bookcovermatcher.core.autoscan.ScanBadge
import com.bookcovermatcher.core.autoscan.ScanTick
import com.bookcovermatcher.core.excel.CellRange
import com.bookcovermatcher.core.excel.InvalidRangeException
import com.bookcovermatcher.core.excel.JavaZipSource
import com.bookcovermatcher.core.excel.WorkbookImageExtractor
import com.bookcovermatcher.core.excel.comments.CommentImageScanner
import com.bookcovermatcher.core.excel.comments.MediaBytes
import com.bookcovermatcher.core.excel.comments.CommentScanResult
import com.bookcovermatcher.core.excel.comments.WorkbookAnalyzer
import com.bookcovermatcher.core.excel.comments.WorkbookComparison
import com.bookcovermatcher.core.excel.comments.WorkbookMetrics
import com.bookcovermatcher.core.format.Formatting
import com.bookcovermatcher.core.net.ConnectivityMonitor
import com.bookcovermatcher.core.online.DiscoveryDrafts
import com.bookcovermatcher.core.remote.AuthState
import android.util.Log
import androidx.compose.ui.graphics.asImageBitmap
import com.bookcovermatcher.core.remote.RemoteDiagnostics
import com.bookcovermatcher.core.remote.RemoteResult
import com.bookcovermatcher.core.remote.RemoteState
import com.bookcovermatcher.core.remote.RemoteFailure
import com.bookcovermatcher.core.remote.RemoteItem
import com.bookcovermatcher.core.remote.RemoteNotices
import com.bookcovermatcher.core.remote.RemoteWorkbookSource
import com.bookcovermatcher.core.remote.failureOrNull
import com.bookcovermatcher.core.remote.isRetryable
import com.bookcovermatcher.core.remote.isUsable
import com.bookcovermatcher.core.remote.message
import com.bookcovermatcher.core.search.CatalogBuilder
import com.bookcovermatcher.core.search.CatalogIndex
import com.bookcovermatcher.core.search.CatalogIndexStore
import com.bookcovermatcher.core.search.IndexCache
import com.bookcovermatcher.core.search.RankedMatch
import com.bookcovermatcher.core.vision.PixelImage
import com.bookcovermatcher.core.wishlist.BatchReport
import com.bookcovermatcher.core.wishlist.ArtistFields
import com.bookcovermatcher.core.wishlist.BookmarkForm
import com.bookcovermatcher.core.wishlist.BookmarkPresentation
import com.bookcovermatcher.core.wishlist.BookmarkRules
import com.bookcovermatcher.core.wishlist.InvalidItemException
import com.bookcovermatcher.core.wishlist.ItemDraft
import com.bookcovermatcher.core.wishlist.ItemKind
import com.bookcovermatcher.core.wishlist.Library
import com.bookcovermatcher.core.wishlist.MatchType
import com.bookcovermatcher.core.wishlist.SavedItem
import com.bookcovermatcher.core.wishlist.SearchSession
import com.bookcovermatcher.core.wishlist.SessionDraft
import com.bookcovermatcher.core.wishlist.SessionKind
import com.bookcovermatcher.core.wishlist.WishlistFolder
import com.bookcovermatcher.core.wishlist.FolderCreation
import com.bookcovermatcher.core.wishlist.WishlistRepository
import com.bookcovermatcher.data.ImageFiles
import com.bookcovermatcher.data.AndroidConnectivityMonitor
import com.bookcovermatcher.data.CommentImageCache
import com.bookcovermatcher.data.ImportResult
import com.bookcovermatcher.data.LensReturnStore
import com.bookcovermatcher.data.ModelStore
import com.bookcovermatcher.data.Prefs
import com.bookcovermatcher.data.LocalWorkbookSource
import com.bookcovermatcher.data.LocalOrigin
import com.bookcovermatcher.data.SourceObservation
import com.bookcovermatcher.data.WorkbookSourceStatus
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.launchKey
import com.bookcovermatcher.data.launchWorkbook
import com.bookcovermatcher.data.matchesCopy
import com.bookcovermatcher.data.sourceLabel
import com.bookcovermatcher.data.canUpdateCloud
import com.bookcovermatcher.data.verifiedRecordObservation
import com.bookcovermatcher.data.DocumentRecordSync
import com.bookcovermatcher.data.StagedWorkbook
import com.bookcovermatcher.data.WorkbookFiles
import com.bookcovermatcher.data.WorkbookLibrary
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.author.AuthorContentRepository
import com.bookcovermatcher.data.author.AuthorFileCache
import com.bookcovermatcher.data.author.AuthorImageDecoder
import com.bookcovermatcher.data.author.AuthorState
import com.bookcovermatcher.data.author.DecodedImage
import com.bookcovermatcher.data.author.HttpAuthorRemote
import com.bookcovermatcher.core.author.AuthorProfile
import com.bookcovermatcher.data.onedrive.GraphWorkbookSource
import com.bookcovermatcher.data.auth.BrowserAuthSessions
import com.bookcovermatcher.data.onedrive.OneDriveAuth
import com.bookcovermatcher.data.onedrive.OneDriveBrowse
import com.bookcovermatcher.data.onedrive.OneDriveImportOutcome
import com.bookcovermatcher.data.onedrive.OneDriveListing
import com.bookcovermatcher.data.onedrive.OneDriveNavigation
import com.bookcovermatcher.data.onedrive.OneDriveSession
import com.bookcovermatcher.data.onedrive.OneDriveUpdateSession
import com.bookcovermatcher.data.onedrive.RemoteCheck
import com.bookcovermatcher.data.onedrive.SafeWorkbookDownload
import com.bookcovermatcher.data.onedrive.UpdateOutcome
import com.bookcovermatcher.online.OnlineSearchController
import com.bookcovermatcher.vision.AndroidImageCodec
import com.bookcovermatcher.vision.OrtClipEmbedder
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Keep only the selected snapshot identity across Picker retries and Android recreation. */
internal class DrivePickerTarget(entry: SavedWorkbook) : java.io.Serializable {
    val fileId = requireNotNull(entry.remote).itemId
    val savedId = entry.id
    val requestId = java.util.UUID.randomUUID()
    private val binding = entry.launchKey()
    private val sha256 = entry.sha256
    private val tag = entry.remote?.eTag
    private val contentTag = entry.remote?.cTag

    fun resolve(authorizedFileId: String, saved: List<SavedWorkbook>): SavedWorkbook? =
        saved.launchWorkbook(binding)?.takeIf {
            val link = it.remote ?: return@takeIf false
            it.sha256 == sha256 && fileId == authorizedFileId && link.itemId == fileId &&
                link.eTag == tag && link.cTag == contentTag && SelectedDriveFile.isPickerLink(it)
        }
}

/** The tapped revision owns the observation, even if Picker finds a different saved copy. */
internal class DriveSourceCheck(
    private val target: DrivePickerTarget,
    private val epoch: Long,
    verifiedAt: Long?,
    startedAt: Long,
) {
    val checking = SourceObservation("Checking source…", startedAt, lastVerifiedAt = verifiedAt)

    fun accepts(request: DrivePickerTarget, currentEpoch: Long): Boolean =
        request.requestId == target.requestId && currentEpoch == epoch

    fun result(
        saved: List<SavedWorkbook>, outcome: GoogleDriveImportOutcome, stamp: Long,
    ): SourceObservation? {
        target.resolve(target.fileId, saved) ?: return null
        val verified = checking.lastVerifiedAt
        return when (outcome) {
            is GoogleDriveImportOutcome.Imported -> {
                if (outcome.workbookId == target.savedId)
                    SourceObservation("Up to date with Drive", stamp, verified = true)
                else {
                    val other = saved.singleOrNull { it.id == outcome.workbookId } ?: return null
                    if (!SelectedDriveFile.isPickerLink(other) || other.remote?.itemId != target.fileId) return null
                    SourceObservation("Drive changed · saved copy kept", stamp, changed = true, lastVerifiedAt = verified)
                }
            }
            is GoogleDriveImportOutcome.Failed ->
                SourceObservation(WorkbookSourceStatus.failure(outcome.failure), stamp, lastVerifiedAt = verified)
            GoogleDriveImportOutcome.Cancelled ->
                SourceObservation("Drive check cancelled", stamp, lastVerifiedAt = verified)
        }
    }
}

/**
 * Holds everything the screen shows and runs the three jobs of the app:
 * capture a cover (camera / Auto Scan / photo), match it against a workbook range, keep the wishlist.
 *
 * Counterpart of v1's `main.js`, `auto-scan.js` and `wishlist.js` state handling.
 */
class MainViewModel internal constructor(app: Application, startBackgroundServices: Boolean) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, true)

    internal val plugins = PluginManager(
        bundledPlugins + editionPlugins,
        PluginSettings(File(app.filesDir, "plugin-settings")) { id ->
            initialPluginSelection(id, OnlineSearchPrefs(app).explicitProviderIds)
        },
        viewModelScope,
        catalogue = editionCatalogue,
    )


    private val prefs = Prefs(app)
    private val modelStore = ModelStore(app)
    private val codec = AndroidImageCodec()
    private val indexCache = IndexCache(File(app.cacheDir, "index"))
    private val wishlist = WishlistRepository(File(app.filesDir, "wishlist"))
    private val wishlistExecutor = Executors.newSingleThreadExecutor()
    private val wishlistDispatcher = wishlistExecutor.asCoroutineDispatcher()

    val camera = CameraController(app)

    private val _ui = MutableStateFlow(UiState(autoScan = prefs.autoScan, rangeText = prefs.range,
        launchWorkbookKey = prefs.launchWorkbookKey))
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    /**
     * The optional online feature (the Search destination's Online tab). Owned here so it sees every
     * captured cover and shares the toast channel, but it keeps its own state flow ([online]) and
     * never touches the offline matcher. Everything in it is inert until the user switches it on.
     */
    private fun activeGroups() = plugins.rows.value.mapNotNull { it.contribution as? ActivePlatforms }

    val online = OnlineSearchController(app, viewModelScope,
        activeGroups = ::activeGroups,
        onMessage = ::showToast,
    )

    /**
     * Offline preview of the workbook's legacy comment images (v2.3.0). Owned here so it can see the
     * staged workbook, but it keeps its own state flow and only reads: no matching, no network.
     */
    val comments = WorkbookCommentsController(app, viewModelScope, onMessage = ::showToast)

    /**
     * Device connectivity (v2.6.0-dev.1), injected rather than read where it is needed.
     *
     * The OneDrive import and the explicit remote check are its **only** call sites: opening,
     * parsing, rescanning, renaming and removing a saved workbook must keep working with no network,
     * so no local path may consult it. It is a plain object with one callback, closed in [onCleared]
     * so a finished screen leaves no platform listener registered.
     */
    val connectivity: ConnectivityMonitor = AndroidConnectivityMonitor(app)

    /** Saved workbooks: app-managed copies under files/workbooks, with their own JSON index. */
    private val library = WorkbookLibrary(File(app.filesDir, "workbooks"))
    private val commentsCacheDir = File(app.filesDir, "comments")

    /**
     * OneDrive import (v2.6.0-dev.1 Phase 4).
     *
     * The pieces are the Phase 3 ones, wired once: MSAL sign-in behind [OneDriveAuth], the Graph source
     * behind [RemoteWorkbookSource], and [OneDriveSession] which owns every decision (preflight, listing,
     * download, commit). Nothing here is a second library or a second remote abstraction — the import
     * lands in [library], the same store the local `Import` uses.
     *
     * The downloader writes `*.part` files into the library directory: the library ignores files it did
     * not record, so a partial download is invisible to it, and the file is deleted after the commit.
     */
    private val oneDriveAuth: OneDriveAuth = BrowserAuthSessions.microsoft
    private val oneDriveSource: RemoteWorkbookSource = GraphWorkbookSource(oneDriveAuth)

    /** The one downloader both OneDrive flows use: `*.part` files in the library directory. */
    private val downloads = SafeWorkbookDownload(File(app.filesDir, "workbooks"))

    private val oneDriveSession = OneDriveSession(
        source = oneDriveSource,
        connectivity = connectivity,
        library = library,
        downloader = downloads,
        account = { BrowserAuthSessions.microsoft.account },
        generation = { BrowserAuthSessions.microsoft.generation },
    )

    /**
     * The Author page (v2.6.0 amendment): the README bundled in the APK as the first fallback, a disk cache for the
     * last copy that passed validation, and a fetcher restricted to the hosts the README legitimately uses.
     */
    private val authorRepository = AuthorContentRepository(
        cache = AuthorFileCache(File(app.filesDir, "author")),
        remote = HttpAuthorRemote(),
        bundledReadme = {
            runCatching {
                app.assets.open(AuthorProfile.README_ASSET).bufferedReader().use { it.readText() }
            }.getOrDefault("")
        },
        // Density matters for the vectors: a badge is 20 dp tall, so on a 2.625× screen it must be rasterised at
        // 52 px rather than 20 px, or the compositor enlarges it and the icon looks soft (v2.6.0 crash-fix 3).
        decode = { bytes ->
            AuthorImageDecoder.decode(bytes, density = app.resources.displayMetrics.density)
        },
    )

    /** The explicit remote check and the verified replacement (v2.6.0-dev.1 Phase 5). */
    private val oneDriveUpdates = OneDriveUpdateSession(
        source = oneDriveSource,
        connectivity = connectivity,
        library = library,
        downloader = downloads,
        mayAccess = ::mayCheckSource,
        generation = { BrowserAuthSessions.microsoft.generation },
    )

    /** The one OneDrive operation in flight: a listing page, or a download+import. */
    private var oneDriveJob: Job? = null

    /**
     * The interactive sign-in in flight, tracked separately from the listing/download job so that closing
     * the panel cancels the *wait* for MSAL's answer without disturbing anything else
     * (v2.6.0-dev.1 crash-fix-5). Without this, a browser that never redirects back left the sign-in
     * coroutine waiting for a callback that could not arrive.
     */
    private var signInJob: Job? = null

    /**
     * Counter for the import flow (v2.6.0-dev.1 Phase 6).
     *
     * Every job takes a number, and only the job holding the current number may clear the "in flight"
     * flags — so a superseded or cancelled job can neither erase the spinner of the job that replaced it
     * nor leave its own spinner running for ever.
     */
    private var oneDriveSeq = 0L

    /** The one remote check/update in flight (v2.6.0-dev.1 Phase 5). */
    private var rescanJob: Job? = null

    /**
     * Counter for the rescan/update flow.
     *
     * Every state write and every commit compares it, so a result that belongs to a superseded or
     * cancelled attempt can never overwrite newer state or install bytes the user cancelled.
     */
    private var rescanSeq = 0L

    /** Fires once per accepted cover (flash + haptic in the UI). */
    private val _captureEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val captureEvents: SharedFlow<Unit> = _captureEvents.asSharedFlow()

    @Volatile private var embedder: OrtClipEmbedder? = null
    private val capturing: Boolean get() = _ui.value.coverLoading
    @Volatile private var targetEmbedding: FloatArray? = null
    @Volatile private var lastRanked: List<RankedMatch> = emptyList()
    private var staged: StagedWorkbook? = null
        set(value) {
            field = value
            if (nextCoverRequests.sheet != null) records.forgetAccess()
            nextCoverRequests.clear()
        }
    internal val nextCoverRequests = NextCoverRequests()

    /**
     * The single path that creates a user-named folder (v2.3.0 fix). `createFolder()` only opens the
     * dialog; this is the only place the repository's `createFolder` is called from that flow, and it
     * refuses blank names and repeated taps.
     */
    private val folderCreation = FolderCreation { name ->
        withContext(wishlistDispatcher) { wishlist.createFolder(name) }
        refreshLibrary()
    }
    private var memo: Pair<String, CatalogIndex>? = null

    private var matchJob: Job? = null
    private var toastJob: Job? = null
    private var promptJob: Job? = null
    private var toastSeq = 0L
    private var promptSeq = 0L
    private var announceCameraReady = false

    /** The picker's pending work: nothing is written until the user confirms a folder. */
    private var pickerMode: PickerMode = PickerMode.ADD_ITEMS
    private var pickerDrafts: List<ItemDraft> = emptyList()
    private var pickerExistingIds: List<String> = emptyList()
    private var pickerScanThumb: ByteArray? = null
    private var pickerOriginal: ByteArray? = null
    private var pickerQuery: String? = null

    /**
     * The original picture behind the current cover: the frame the camera handed over, or the photo the
     * user picked, JPEG-encoded at its own resolution (see [applyCapture]).
     *
     * Kept so that saving a result profile can store the real image and not only the 224-pixel
     * thumbnail. Cleared when the cover itself is cleared, so a profile can never inherit a picture of
     * a different book.
     */
    private var lastOriginalJpeg: ByteArray? = null

    private val lensReturn = LensReturnStore(app)
    private val lensLock = Mutex()
    private var lensEpoch = 0L
    private var lensExpiry: Job? = null
    private var restoringLens: Deferred<Boolean>? = null

    // Enter on Main. Serialize private cache access across launches, cancellation and return.
    private suspend fun <T> lensIo(block: suspend () -> T): T =
        lensLock.withLock { withContext(Dispatchers.IO) { block() } }

    internal fun discardLensReturn() {
        lensEpoch++
        lensExpiry?.cancel()
        viewModelScope.launch { lensIo { lensReturn.clear() } }
    }

    /** Call immediately before Lens. Never substitute a similarly named or byte-identical file. */
    internal suspend fun prepareLensReturn(): Boolean {
        val epoch = ++lensEpoch
        lensExpiry?.cancel()
        val jpeg = lastOriginalJpeg
        val source = staged
        val state = _ui.value
        if (jpeg == null || state.target == null || capturing || state.workbookLoading || state.libraryBusy ||
            (state.workbook == null) != (source == null) ||
            (comments.ui.value.open && state.openWorkbookId != source?.entryId)) {
            discardLensReturn()
            return false
        }
        val saved = try {
            lensIo {
                lensReturn.clear()
                val entry = if (source == null) null else {
                    val book = source.entryId?.let(library::byId) ?: return@lensIo false
                    if (book.launchKey() != state.workbook?.savedKey ||
                        book.sha256 != source.sha256 || book.sizeBytes != source.sizeBytes ||
                        library.fileOf(book) != source.file) return@lensIo false
                    book
                }
                lensReturn.save(jpeg, entry)
            }
        } catch (e: CancellationException) {
            if (epoch == lensEpoch) discardLensReturn()
            throw e
        } catch (_: Exception) {
            false
        }
        if (epoch != lensEpoch) return false
        if (!saved) {
            discardLensReturn()
            return false
        }
        lensExpiry = viewModelScope.launch {
            delay(LensReturnStore.TTL_MS)
            if (epoch == lensEpoch) discardLensReturn()
        }
        return true
    }

    private fun canRestoreLensReturn(): Boolean {
        val state = _ui.value
        return lastOriginalJpeg == null && state.target == null && staged == null && state.workbook == null &&
            state.openWorkbookId == null && !comments.ui.value.open && !state.cameraWanted && !capturing &&
            cropReview.value == null && !state.workbookLoading && !state.libraryBusy && !state.isBusy
    }

    /** Before accepting a validated source link. A warm session always wins. No provider is opened. */
    internal suspend fun restoreLensReturn(): Boolean {
        // Rotation can cancel a dialog while the one-use cache is being consumed. Finish the
        // restore in the original ViewModel, and let a recreated dialog join it if necessary.
        restoringLens?.takeIf { it.isActive }?.let { return it.await() }
        val task = viewModelScope.async { consumeLensReturn() }
        restoringLens = task
        return task.await()
    }

    private suspend fun consumeLensReturn(): Boolean {
        if (!canRestoreLensReturn()) {
            discardLensReturn()
            return false
        }
        val epoch = ++lensEpoch
        val (saved, thumb, cover) = try {
            lensIo {
                val recovery = lensReturn.take(library) ?: return@lensIo null
                recovery.workbook?.let { openWorkbook(library.fileOf(it)).close() }
                val image = codec.decodePhoto(recovery.jpeg, AndroidImageCodec.OCR_MAX_EDGE) ?: return@lensIo null
                val thumb = codec.makeThumbJpeg(image, Config.THUMB_SCAN_W * Config.THUMB_PIXEL_SCALE,
                    Config.THUMB_SCAN_H * Config.THUMB_PIXEL_SCALE)
                Triple(recovery, thumb, codec.encodeJpeg(image, AndroidImageCodec.OCR_MAX_EDGE))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return false
        if (epoch != lensEpoch || !canRestoreLensReturn() ||
            android.os.SystemClock.elapsedRealtime() >= saved.deadline) return false
        val book = saved.workbook
        staged = book?.let { StagedWorkbook(library.fileOf(it), it.displayName, it.sizeBytes, it.sha256, it.id) }
        lastOriginalJpeg = saved.jpeg
        targetEmbedding = null // computed lazily if the user chooses offline matching
        lastRanked = emptyList()
        online.onCapture(cover)
        _ui.update { it.copy(
            target = TargetUi(thumb, describeEmbedding(null)), imageName = "Restored cover",
            workbook = book?.let { b -> WorkbookUi(b.displayName, Formatting.fileSize(b.sizeBytes), b.launchKey()) },
            results = ResultsUi.Empty, online = online.ui.value,
        ) }
        return true
    }

    /** What the green bar's "Remove" undoes: exactly the add that produced it. */
    private var lastAdd: LastAdd? = null


    private val sourceJobs = mutableMapOf<String, Job>()
    private var sourceEpoch = 0L
    private var driveSourceCheck: DriveSourceCheck? = null
    private var relinkCloudTarget: String? = null

    init {
        viewModelScope.launch { lensIo { lensReturn.prune() } }
        // Safe OneDrive diagnostics (v2.6.0-dev.1 crash-fix-5): stage, sanitized endpoint path, HTTP
        // status and Graph's own error code. Never a header, a token, a body, an account or a file name.
        // This is what makes "which request failed" answerable from logcat instead of inference.
        RemoteDiagnostics.sink = { line -> Log.w("OneDrive", line) }
        // The Author page is refreshed once per launch, and never from a composable (v2.6.0 amendment). This init
        // block runs once per ViewModel — which survives configuration changes — so a recomposition, a rotation or
        // a second visit to the Licences tab cannot start another download. The cached copy is published first, so
        // the page is complete offline before any request is made.
        viewModelScope.launch {
            authorRepository.state.collect { state ->
                _ui.update { it.copy(author = state.toUi()) }
            }
        }
        if (startBackgroundServices) viewModelScope.launch(Dispatchers.IO) {
            authorRepository.loadCached()
            authorRepository.refresh()
        }
        if (_ui.value.autoScan) camera.autoSink = AutoScanSink(::onAutoTick)
        if (startBackgroundServices) prepareModel()
        refreshLibrary()
        refreshSavedWorkbooks()
        viewModelScope.launch {
            var previous = emptyList<ActivePlatforms>()
            plugins.rows.collect {
                val active = activeGroups()
                if (previous != active) online.refreshCataloguePlugins()
                previous = active
            }
        }
        // The online controller owns its own StateFlow; mirror it into UiState. Without this the
        // panel keeps drawing the default (off) state and never shows the switch the user flipped
        // - the actual reason online search appeared nonfunctional.
        viewModelScope.launch {
            online.ui.collect { onlineState ->
                _ui.update { state -> state.copy(online = onlineState) }
            }
        }
        // The OneDrive sign-in component owns its own flow too. Mirroring it here keeps the panel's
        // signed-in state truthful (a silent renewal that expired shows "signed out") without the UI
        // ever touching MSAL. Only a user-facing label crosses over — never a token.
        viewModelScope.launch {
            oneDriveAuth.state.collect { auth ->
                invalidateSourceChecks()
                _ui.update { state ->
                    state.copy(
                        microsoftAccount = BrowserAuthSessions.microsoft.account,
                        oneDrive = state.oneDrive.copy(
                            signedIn = auth is AuthState.SignedIn,
                            accountLabel = labelOf(auth),
                            expired = auth is AuthState.Expired,
                        ),
                    )
                }
            }
        }
        viewModelScope.launch {
            comments.ui.collect { commentState ->
                _ui.update { state -> state.copy(comments = commentState) }
            }
        }
    }

    // =====================================================================================
    // Model
    // =====================================================================================

    private fun prepareModel() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                var installed = modelStore.installed()
                if (installed == null && modelStore.hasBundledAsset()) {
                    setModel(ModelUi.Installing("Preparing the image model", null))
                    installed = modelStore.installBundled()
                }
                if (installed == null) setModel(ModelUi.Missing) else openEmbedder(installed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setModel(ModelUi.Failed(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    /** Copies a model file chosen by the user into the app and loads it. */
    fun importModel(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                setModel(ModelUi.Installing("Copying the model", null))
                val installed = modelStore.importFrom(uri) { bytes ->
                    setModel(ModelUi.Installing("Copying the model ${Formatting.fileSize(bytes)}", null))
                }
                openEmbedder(installed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setModel(ModelUi.Failed(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    private fun openEmbedder(installed: ModelStore.Installed) {
        setModel(ModelUi.Installing("Loading the image model", null))
        try {
            val e = OrtClipEmbedder.open(installed.file, installed.fingerprint)
            embedder?.close()
            embedder = e
            setModel(ModelUi.Ready(e.dim, installed.sizeBytes))
        } catch (t: Throwable) {
            modelStore.remove()
            val msg = t.message ?: t.javaClass.simpleName
            setModel(ModelUi.Failed("The model could not be loaded: $msg"))
        }
    }

    private fun setModel(m: ModelUi) = _ui.update { it.copy(model = m) }

    // =====================================================================================
    // Camera + capture
    // =====================================================================================

    /** Called by the UI before it asks for the camera permission; [announce] shows "Camera ready" once live. */
    fun noteCameraStartIntent(announce: Boolean) { announceCameraReady = announce }

    fun onCameraPermission(granted: Boolean) {
        if (granted) {
            _ui.update { it.copy(cameraWanted = true, cameraLive = false, cameraRestart = it.cameraRestart + 1, cameraBadge = "Starting") }
        } else {
            announceCameraReady = false
            _ui.update { it.copy(cameraWanted = false, cameraLive = false, cameraBadge = "Camera off") }
            showToast("Camera permission denied. Upload an image instead.", ToastKind.ERR)
        }
    }

    fun onCameraLive() {
        _ui.update {
            it.copy(cameraLive = true, scanTick = null, cameraBadge = if (it.autoScan) ScanBadge.AUTO_ON else ScanBadge.LIVE)
        }
        if (announceCameraReady) {
            announceCameraReady = false
            showToast("Camera ready \u2014 tap Scan again to capture.", ToastKind.OK)
        }
    }

    fun onCameraError(message: String) {
        announceCameraReady = false
        _ui.update { it.copy(cameraWanted = false, cameraLive = false, scanTick = null, cameraBadge = "Camera off") }
        showToast("Camera error: $message", ToastKind.ERR)
    }

    /** One reservation covers camera acquisition or image decode, crop and thumbnail generation.
     * Auto Scan can run on the analysis thread. Never let a second capture outrun the first. */
    private fun reserveCover(): Boolean {
        while (true) {
            val state = _ui.value
            if (state.isBusy || cropReview.value != null || records.ui.value != null) return false
            if (_ui.compareAndSet(state, state.copy(coverLoading = true))) return true
        }
    }

    private fun releaseCover() = _ui.update { it.copy(coverLoading = false) }

    fun captureManual() {
        if (!reserveCover()) return
        viewModelScope.launch {
            var encoding = false
            try {
                val frame = camera.captureCover()
                applyCapture(frame, auto = false)
                encoding = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast(e.message ?: "Could not capture the frame.", ToastKind.ERR)
            } finally {
                if (!encoding) releaseCover()
            }
        }
    }

    internal val cropReview = kotlinx.coroutines.flow.MutableStateFlow<com.bookcovermatcher.camera.CoverReview?>(null)

    /** A result is only a proposed replacement until the reader accepts crop review. */
    internal fun reviewLensImage(image: PixelImage) {
        if (!reserveCover()) return
        closeCamera()
        cropReview.value = com.bookcovermatcher.camera.CoverReview(image, "Lens.jpg", null)
    }

    internal fun finishCrop(image: PixelImage?) {
        val pending = cropReview.value ?: return
        cropReview.value = null
        if (image == null) releaseCover()
        else if (capturing || reserveCover()) applyCapture(image, auto = false, imageName = pending.name)
    }

    /** A photo chosen from the gallery instead of the camera. */
    fun onImagePicked(uri: Uri) {
        if (!reserveCover()) return
        discardLensReturn()
        closeCamera()
        viewModelScope.launch {
            try {
                val picked = withContext(Dispatchers.IO) {
                    val bytes = getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val block = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(block)
                            if (n < 0) break
                            if (output.size() + n > 32 * 1024 * 1024) throw IOException("Choose a photo under 32 MB.")
                            output.write(block, 0, n)
                        }
                        output.toByteArray()
                    } ?: throw IOException("Cannot open the selected image.")
                    val image = codec.decodePhoto(bytes, 2048)
                        ?: throw IOException("Unsupported or corrupt image file.")
                    // The picker's provider knows the real file name; a content:// URI does not.
                    val label = ImageFiles.labelFor(
                        resolvedName = ImageFiles.displayName(getApplication(), uri),
                        lastPathSegment = uri.lastPathSegment,
                        mimeType = getApplication<Application>().contentResolver.getType(uri),
                    )
                    com.bookcovermatcher.camera.CoverReview.fromPhoto(image, label)
                }
                // The name is applied only after a successful decode: a failed pick must not show a
                // file name next to the previous cover.
                cropReview.value = picked
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast("Could not read the image. Choose a valid photo under 32 MB.", ToastKind.ERR)
            } finally {
                if (cropReview.value == null) releaseCover()
            }
        }
    }

    /** Makes [image] the cover to search for: thumbnail + embedding. */
    private fun applyCapture(image: PixelImage, auto: Boolean, imageName: String? = null) {
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val thumb = codec.makeThumbJpeg(
                    image,
                    Config.THUMB_SCAN_W * Config.THUMB_PIXEL_SCALE,
                    Config.THUMB_SCAN_H * Config.THUMB_PIXEL_SCALE,
                )
                // The original image for a saved result profile: the same pixels at their own
                // resolution, not the 224-pixel thumbnail. `maxEdge` is the picture's own long edge, so
                // nothing is downscaled here; the only transformation is JPEG encoding, and a picked
                // photo is bounded by `Config.MAX_IMAGE_DECODE` before it ever reaches this point.
                val original = try {
                    codec.encodeJpeg(
                        image,
                        maxOf(image.width, image.height),
                        AndroidImageCodec.ORIGINAL_QUALITY,
                    )
                } catch (e: Exception) {
                    // A missing original must not break the capture: the profile then keeps only what
                    // was captured, and the detail view says so instead of showing a wrong picture.
                    null
                }
                val emb = embedder?.embed(image)
                // Prepare the shareable image locally even if services are disabled. A later
                // opt-in must use this exact capture. Publish both together on the UI dispatcher.
                val cover = codec.encodeJpeg(image, AndroidImageCodec.OCR_MAX_EDGE)
                withContext(Dispatchers.Main.immediate) {
                    online.onCapture(cover)
                    discardLensReturn()
                    lastOriginalJpeg = original ?: cover
                    targetEmbedding = emb
                    lastRanked = emptyList()
                    _ui.update {
                        it.copy(
                            target = TargetUi(thumb, describeEmbedding(emb)),
                            imageName = imageName, results = ResultsUi.Empty,
                            online = online.ui.value,
                        )
                    }
                    _captureEvents.tryEmit(Unit)
                    if (!auto) {
                        closeCamera()
                        showToast("Cover ready", ToastKind.OK)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast("Could not process the capture: " + (e.message ?: e.toString()), ToastKind.ERR)
            } finally {
                releaseCover()
            }
        }
    }

    private fun describeEmbedding(e: FloatArray?) =
        if (e == null) "Ready for a record or text reading" else "Ready for comparison"

    // =====================================================================================
    // Auto Scan
    // =====================================================================================

    fun closeCamera() {
        _ui.update { it.copy(cameraWanted = false, cameraLive = false, scanTick = null, cameraBadge = "Camera off") }
    }

    fun toggleAutoScan() {
        if (_ui.value.isBusy) return
        val next = !_ui.value.autoScan
        prefs.autoScan = next
        camera.autoSink = if (next) AutoScanSink(::onAutoTick) else null
        _ui.update {
            it.copy(
                autoScan = next,
                scanTick = null,
                cameraBadge = when {
                    next && it.cameraLive -> ScanBadge.AUTO_ON
                    next -> ScanBadge.AUTO_ARMED
                    it.cameraLive -> ScanBadge.LIVE
                    else -> ScanBadge.TAP_TO_START
                },
            )
        }
    }

    private fun onAutoTick(tick: ScanTick, image: PixelImage?): Boolean {
        val state = _ui.value
        if (!state.autoScan || state.isBusy || capturing || !state.cameraLive ||
            state.tab != AppTab.HOME || cropReview.value != null || records.ui.value != null) return false
        _ui.update { it.copy(scanTick = tick, cameraBadge = ScanBadge.text(tick)) }
        if (image != null) {
            if (!reserveCover()) return false
            applyCapture(image, auto = true)
        }
        return true
    }

    // =====================================================================================
    // Spreadsheet + matching
    // =====================================================================================

    fun setRange(text: String) {
        prefs.range = text
        _ui.update { it.copy(rangeText = text) }
    }

    fun onWorkbookPicked(uri: Uri) {
        discardLensReturn()
        viewModelScope.launch {
            lastRanked = emptyList()
            _ui.update { it.copy(workbookLoading = true, results = ResultsUi.Initial) }
            try {
                val st = withContext(Dispatchers.IO) {
                    val s = WorkbookFiles.stage(getApplication<Application>(), uri)
                    openWorkbook(s.file).close()          // fail early on files that are not workbooks
                    s
                }
                staged = st
                _ui.update { it.copy(workbook = WorkbookUi(st.displayName, Formatting.fileSize(st.sizeBytes)), workbookLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                staged = null
                _ui.update { it.copy(workbook = null, workbookLoading = false) }
                showToast("Error: " + (e.message ?: e.toString()), ToastKind.ERR)
            }
        }
    }

    internal val records: WorkbookRecordController = WorkbookRecordController(app, viewModelScope, library,
        continuation = { nextCoverRequests.sheet }, onUnconfirmed = {
        invalidateSourceChecks()
        refreshSavedWorkbooks()
    }) { entry, sheet, query, afterSave ->
        invalidateSourceChecks()
        memo = null
        lastRanked = emptyList()
        _ui.update { it.copy(results = ResultsUi.Initial) }
        installUpdatedWorkbook(entry, preview = !afterSave.continues)
        if (!afterSave.continues) {
            comments.selectSheet(sheet.sheet.name)
            comments.showSection(CommentsSection.CATALOGUE)
            comments.setCatalogueQuery(query)
        }
        // Scan next may close the preview and invalidate old checks during installation.
        refreshSavedWorkbooks(verifiedRecord = entry)
        val where = when (entry.origin) {
            WorkbookOrigin.GOOGLE_DRIVE -> "Google Drive"
            WorkbookOrigin.ONEDRIVE -> "OneDrive"
            else -> entry.displayName
        }
        showToast("Saved row ${sheet.row + 1} in $where.", ToastKind.OK)
        if (afterSave.continues) {
            resetCover()
            closeCamera()
            closeLibrary()
            selectTab(AppTab.HOME)
            nextCoverRequests.schedule(entry, sheet.sheet.name, afterSave)
        }
    }

    private fun followUpWorkbook(): SavedWorkbook? {
        val state = _ui.value
        val source = staged ?: return null
        if (state.tab != AppTab.HOME || state.libraryOpen || state.comparison.open ||
            state.savedPickerOpen || comments.ui.value.open || records.ui.value != null ||
            state.workbookLoading || capturing || cropReview.value != null) return null
        return source.entryId?.let(library::byId)?.takeIf {
            it.sha256 == source.sha256 && it.launchKey() == state.workbook?.savedKey
        }
    }

    internal fun claimNextCover(request: NextCoverRequest) =
        nextCoverRequests.claim(request, followUpWorkbook())

    internal fun nextImageResult(id: String?, uri: Uri?) {
        if (!nextCoverRequests.finish(id, AfterSaveAction.PICK_IMAGE, followUpWorkbook())) return
        if (uri != null) onImagePicked(uri) else records.forgetAccess()
    }

    internal fun nextCameraResult(id: String?, granted: Boolean) {
        if (!nextCoverRequests.finish(id, AfterSaveAction.SCAN_COVER, followUpWorkbook())) return
        if (!granted) records.forgetAccess()
        onCameraPermission(granted)
    }

    internal fun nextCoverUnavailable(request: NextCoverRequest) {
        if (nextCoverRequests.finish(request.id, request.action, followUpWorkbook())) {
            records.forgetAccess()
            showToast("Row saved. Use Choose image or Camera to continue.", ToastKind.INFO)
        }
    }

    fun clearCover() {
        if (_ui.value.isBusy || capturing || cropReview.value != null || records.ui.value != null) return
        resetCover()
    }

    private fun resetCover() {
        discardLensReturn()
        lastOriginalJpeg = null
        targetEmbedding = null
        lastRanked = emptyList()
        online.discardCapture()
        _ui.update { it.copy(target = null, imageName = null, results = ResultsUi.Initial, online = online.ui.value) }
    }

    /** A hint only. The form and the final submission each recheck the actual source. */
    internal suspend fun recordDestination(visible: WorkbookUi): String {
        val copy = "Copy only · Reopen a writable original to update it."
        if (_ui.value.workbook !== visible) return copy
        val current = staged ?: return copy
        return withContext(Dispatchers.IO) {
            val entry = current.entryId?.let(library::byId)?.takeIf {
                it.sha256 == current.sha256 && it.launchKey() == visible.savedKey
            }
                ?: return@withContext copy
            when {
                entry.canUpdateCloud() -> "${entry.sourceLabel()} · Review before updating."
                DocumentRecordSync(getApplication<Application>(), library).supported(entry) -> "Original file linked · Updates available after review."
                else -> copy
            }
        }
    }

    /** A library preview can be open over a different staged workbook. Always use the visible one. */
    fun openRecordEditor(
        title: String? = null,
        author: String? = null,
        circle: String? = null,
        url: String? = null,
        editRow: Int? = null,
        editSheet: String? = null,
        identifier: String? = null,
        price: String? = null,
        publisher: String? = null,
        isbns: List<String> = emptyList(),
    ) {
        val current = _ui.value
        if (current.workbookLoading || current.isBusy || current.libraryBusy || !current.remoteUpdate.canRescan ||
            records.ui.value != null) return
        val preview = comments.ui.value.takeIf { it.open }
        val id = if (preview != null) current.openWorkbookId else staged?.entryId
        val entry = id?.let(library::byId)
        if (preview == null && entry != null && (entry.launchKey() != current.workbook?.savedKey ||
                entry.sha256 != staged?.sha256)) {
            showToast("This saved copy changed. Open it again before adding a record.", ToastKind.INFO)
            return
        }
        val source = when {
            entry != null -> StagedWorkbook(library.fileOf(entry), entry.displayName, entry.sizeBytes, entry.sha256, entry.id)
            id == null -> staged
            else -> null
        }
        if (source == null || (preview != null && preview.sha256 != source.sha256)) {
            showToast("Open the workbook you want to add to.", ToastKind.INFO)
            return
        }
        records.open(source, entry?.format ?: source.displayName.substringAfterLast('.'), editSheet ?: preview?.selectedSheet,
            lastOriginalJpeg, title, author, circle, url, editRow, identifier, price, publisher, isbns,
            nextSheet = nextCoverRequests.sheet?.takeIf { preview == null && editRow == null && editSheet == null })
    }

    /**
     * Opens the offline legacy-comment preview for the staged workbook (v2.3.0).
     *
     * Nothing is staged until a workbook has been chosen on Home, so this reports that instead of
     * opening an empty screen. The preview itself only reads the staged copy.
     */
    fun openWorkbookComments() {
        val wb = staged ?: run {
            showToast("Choose a workbook on Home first.", ToastKind.INFO)
            return
        }
        _ui.update { it.copy(openWorkbookId = wb.entryId) }
        comments.open(wb.file, wb.sha256, wb.displayName)
        watchSummary(wb.entryId, wb.sha256)
        wb.entryId?.let { checkWorkbookSource(it) }
    }

    fun closeWorkbookComments() {
        summaryJob?.cancel()
        summaryJob = null
        invalidateSourceChecks()
        _ui.update { it.copy(openWorkbookId = null) }
        comments.close()
    }

    // =====================================================================================
    // Saved workbooks (v2.3.0)
    // =====================================================================================

    fun openLibrary() {
        _ui.update { it.copy(libraryOpen = true) }
        refreshSavedWorkbooks()
    }

    fun closeLibrary() = _ui.update { it.copy(libraryOpen = false) }

    // ---- Home/Search scan source: an already-imported saved workbook (v2.3.0) -------------------

    /** Cold launcher only. Never divert a share, a Lens return, or a manual choice. */
    internal fun openLaunchWorkbook() {
        val key = prefs.launchWorkbookKey ?: return
        viewModelScope.launch {
            if (lensIo { lensReturn.hasPendingReturn() }) return@launch
            val entry = withContext(Dispatchers.IO) { library.list().launchWorkbook(key) }
            val state = _ui.value
            if (prefs.launchWorkbookKey != key || state.workbook != null || state.target != null ||
                state.workbookLoading || state.libraryBusy || state.isBusy || state.libraryOpen ||
                state.savedPickerOpen || state.cameraWanted || state.tab != AppTab.HOME ||
                state.openWorkbookId != null || comments.ui.value.open || capturing || cropReview.value != null) return@launch
            if (entry == null) {
                saveLaunchKey(null)
                showToast("The launch workbook changed. Choose a saved copy.", ToastKind.INFO)
            } else openSavedCopy(entry, fromLaunch = true)
        }
    }

    private fun saveLaunchKey(key: String?) {
        prefs.launchWorkbookKey = key
        _ui.update { it.copy(launchWorkbookKey = key) }
    }

    internal fun setLaunchWorkbook(visible: WorkbookUi, enabled: Boolean) {
        val key = visible.savedKey ?: return
        if (visible !== _ui.value.workbook || _ui.value.workbookLoading) return
        if (!enabled) {
            if (key == prefs.launchWorkbookKey) saveLaunchKey(null)
            return
        }
        val current = staged ?: return
        val entry = current.entryId?.let(library::byId) ?: return
        if (entry.launchKey() == key && current.sha256 == entry.sha256) saveLaunchKey(key)
        else showToast("Reopen this saved workbook first.", ToastKind.INFO)
    }

    fun openSavedWorkbookPicker() {
        _ui.update { it.copy(savedPickerOpen = true) }
        refreshSavedWorkbooks()
    }

    fun closeSavedWorkbookPicker() = _ui.update { it.copy(savedPickerOpen = false) }

    /**
     * Resolve and verify the selected import, including when two cards have the same filename.
     */
    fun useSavedWorkbook(id: String) {
        val entry = library.byId(id) ?: run {
            showToast("That workbook is no longer saved.", ToastKind.ERR)
            refreshSavedWorkbooks()
            return
        }
        openSavedCopy(entry)
    }

    internal fun chooseSavedCopy(entry: SavedWorkbook) = openSavedCopy(entry)

    private fun openSavedCopy(entry: SavedWorkbook, fromLaunch: Boolean = false) {
        val state = _ui.value
        if (state.workbookLoading || state.libraryBusy || state.isBusy || records.ui.value != null) return
        if (!fromLaunch) discardLensReturn()
        val file = library.fileOf(entry)
        val key = entry.launchKey()
        viewModelScope.launch {
            lastRanked = emptyList()
            _ui.update { it.copy(workbookLoading = true, results = ResultsUi.Initial) }
            try {
                val current = withContext(Dispatchers.IO) {
                    check(entry.matchesCopy(file))
                    openWorkbook(file).close()
                    library.byId(entry.id)
                }
                check(current != null && current.launchKey() == key && current.sha256 == entry.sha256)
                staged = StagedWorkbook(file, current.displayName, current.sizeBytes, current.sha256, entryId = current.id)
                _ui.update {
                    it.copy(
                        workbook = WorkbookUi(current.displayName, Formatting.fileSize(current.sizeBytes), key),
                        workbookLoading = false, savedPickerOpen = false,
                    )
                }
                if (!fromLaunch) showToast("Opened ${current.displayName} · ${current.sourceLabel()}", ToastKind.OK)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                staged = null
                if (fromLaunch && prefs.launchWorkbookKey == key) saveLaunchKey(null)
                _ui.update { it.copy(workbook = null, workbookLoading = false) }
                showToast("This saved copy is missing or changed. Reopen the original.", ToastKind.ERR)
                refreshSavedWorkbooks()
            }
        }
    }

    /** Start before authorization, including retries. New imports and record writes never enter this path. */
    internal fun beginDriveSourceCheck(target: DrivePickerTarget): Boolean {
        val state = _ui.value
        val entry = target.resolve(target.fileId, state.savedWorkbooks)
        if (entry == null) {
            showToast("That link has changed. Pick the workbook again.", ToastKind.INFO)
            return false
        }
        val active = driveSourceCheck
        if (active != null) return active.accepts(target, sourceEpoch) // Android recreated the authorizing screen.
        val verified = state.sourceChecks[entry.id]?.lastVerifiedAt ?: entry.remote?.checkedAt
        val check = DriveSourceCheck(target, sourceEpoch, verified, System.currentTimeMillis())
        driveSourceCheck = check
        _ui.update { it.copy(sourceChecks = it.sourceChecks + (entry.id to check.checking)) }
        if (connectivity.isUsableNow()) return true
        finishDriveSourceCheck(target, GoogleDriveImportOutcome.Failed(RemoteFailure.Offline))
        showToast("Drive is offline. Your saved copy is still available.", ToastKind.INFO)
        return false
    }

    internal fun finishDriveSourceCheck(
        target: DrivePickerTarget,
        outcome: GoogleDriveImportOutcome,
        saved: List<SavedWorkbook> = _ui.value.savedWorkbooks,
    ): Boolean {
        val check = driveSourceCheck?.takeIf { it.accepts(target, sourceEpoch) } ?: return false
        driveSourceCheck = null
        val result = check.result(saved, outcome, System.currentTimeMillis())
        val id = target.savedId
        if (_ui.value.sourceChecks[id] !== check.checking) return false
        _ui.update { state ->
            val checks = if (result == null) state.sourceChecks - id else state.sourceChecks + (id to result)
            state.copy(sourceChecks = checks)
        }
        return result != null
    }

    /** The grant belongs to this one transfer. It never enters a UI state or the legacy session. */
    internal fun acceptPickedDriveFile(fileId: String, token: String, target: DrivePickerTarget?) {
        val before = _ui.value
        if (target != null && driveSourceCheck?.accepts(target, sourceEpoch) != true) return
        if (before.libraryBusy || before.workbookLoading || before.isBusy) {
            if (target != null) finishDriveSourceCheck(target, GoogleDriveImportOutcome.Cancelled)
            showToast("Finish the current workbook operation first.", ToastKind.INFO)
            return
        }
        if (!connectivity.isUsableNow()) {
            if (target != null) finishDriveSourceCheck(target, GoogleDriveImportOutcome.Failed(RemoteFailure.Offline))
            showToast("Drive is offline. Your saved copy is still available.", ToastKind.INFO)
            return
        }
        val previous = if (target != null) {
            // Multiple saved revisions may point to the same Drive ID. Only recheck the tapped one.
            val saved = library.list()
            target.resolve(fileId, saved) ?: run {
                finishDriveSourceCheck(target, GoogleDriveImportOutcome.Cancelled, saved)
                showToast("That link has changed. Pick the workbook again.", ToastKind.INFO)
                return
            }
        } else null
        val transport = GoogleDriveSource(fileId).apply { this.token = token }
        val pickerSession = GoogleDriveSession(
            transport, connectivity, library, SafeWorkbookDownload(File(getApplication<Application>().filesDir, "drive-picker")),
        )
        _ui.update { it.copy(libraryBusy = true) }
        viewModelScope.launch {
            val outcome = try {
                val result = try {
                    SelectedDriveFile(transport, pickerSession, library).open(fileId, previous)
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { GoogleDriveImportOutcome.Failed(RemoteFailure.UnexpectedResponse) }
                finally { transport.token = null }
                if (target != null) {
                    val saved = withContext(Dispatchers.IO) { library.list() }
                    if (!finishDriveSourceCheck(target, result, saved)) {
                        if (result is GoogleDriveImportOutcome.Imported) refreshSavedWorkbooks()
                        return@launch
                    }
                }
                result
            } finally {
                _ui.update { it.copy(libraryBusy = false) }
            }
            when (outcome) {
                is GoogleDriveImportOutcome.Imported -> {
                    refreshSavedWorkbooks()
                    val current = _ui.value
                    if (previous?.id == outcome.workbookId) {
                        showToast("This copy is up to date.", ToastKind.OK)
                    } else if (before.openWorkbookId == current.openWorkbookId &&
                        before.libraryOpen == current.libraryOpen && before.comments.open == current.comments.open) {
                        if (current.comments.open || current.libraryOpen) useImportedWorkbookNow(outcome.workbookId)
                        else useSavedWorkbook(outcome.workbookId)
                    } else showToast("Workbook available in Saved workbooks.", ToastKind.OK)
                }
                is GoogleDriveImportOutcome.Failed -> showToast(
                    "Could not open this Drive file. Choose an .xlsx or .xlsm file again or use Android Files.", ToastKind.ERR)
                GoogleDriveImportOutcome.Cancelled -> showToast("Drive import cancelled.", ToastKind.INFO)
            }
        }
    }

    private fun sourceProblem(entry: SavedWorkbook): String? {
        if (SelectedDriveFile.isPickerLink(entry)) return "Use Google Picker to check this file."
        if (WorkbookSourceStatus.needsDriveRelink(entry))
            return WorkbookSourceStatus.RELINK_DRIVE
        if (entry.origin != WorkbookOrigin.ONEDRIVE) return null
        val session = BrowserAuthSessions.microsoft
        return WorkbookSourceStatus.accountProblem(entry, session.account, session.state.value is AuthState.SignedIn)
    }

    private fun mayCheckSource(entry: SavedWorkbook): Boolean {
        val current = library.byId(entry.id) ?: return false
        return entry.origin == WorkbookOrigin.ONEDRIVE && entry.remote != null && sourceProblem(entry) == null &&
            current.origin == entry.origin && current.remote?.itemId == entry.remote.itemId &&
            current.remote?.accountKey == entry.remote.accountKey
    }

    private fun invalidateSourceChecks() {
        sourceEpoch++
        driveSourceCheck = null
        sourceJobs.values.forEach { it.cancel() }
        sourceJobs.clear()
        rescanSeq++
        rescanJob?.cancel()
        _ui.update { it.copy(sourceChecks = emptyMap(), remoteUpdate = it.remoteUpdate.settled().copy(offer = null)) }
    }

    /** Automatic checks are lightweight. Check source and Rescan also compare provider bytes. */
    fun checkWorkbookSource(id: String, verifyContent: Boolean = false) {
        val entry = library.byId(id) ?: return
        sourceJobs.remove(id)?.cancel()
        if (SelectedDriveFile.isPickerLink(entry)) return // Only a deliberate user gesture can authorize.
        if (WorkbookSourceStatus.needsDriveRelink(entry)) {
            _ui.update { it.copy(sourceChecks = it.sourceChecks + (id to SourceObservation(WorkbookSourceStatus.RELINK_DRIVE))) }
            return
        }
        val epoch = sourceEpoch
        val session = if (entry.origin == WorkbookOrigin.ONEDRIVE) BrowserAuthSessions.microsoft else null
        val generation = session?.generation
        sourceJobs[id] = viewModelScope.launch {
            _ui.update { it.copy(sourceChecks = it.sourceChecks + (id to SourceObservation("Checking source…"))) }
            val result = if (entry.origin == WorkbookOrigin.LOCAL) {
                entry.local?.let { link ->
                    withContext(Dispatchers.IO) {
                        LocalWorkbookSource(getApplication()).check(link, if (verifyContent) entry else null)
                    }
                } ?: SourceObservation("Unlinked · original location not recorded")
            } else {
                val problem = sourceProblem(entry)
                if (problem != null) SourceObservation(problem)
                else if (!connectivity.isUsableNow()) SourceObservation(WorkbookSourceStatus.failure(RemoteFailure.Offline))
                else {
                    val probed = try { oneDriveSource.probe(entry.remote!!.itemId) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { RemoteResult.Err(RemoteFailure.UnexpectedResponse) }
                    val stamp = System.currentTimeMillis()
                    when (probed) {
                        is RemoteResult.Err -> SourceObservation(WorkbookSourceStatus.failure(probed.failure), stamp)
                        is RemoteResult.Ok -> when (probed.value) {
                            RemoteState.Missing -> SourceObservation("File unavailable (missing or inaccessible)", stamp)
                            RemoteState.Deleted -> SourceObservation("Deleted from drive (in trash)", stamp)
                            is RemoteState.Present -> {
                                val item = (probed.value as RemoteState.Present).item
                                val path = if (entry.origin == WorkbookOrigin.ONEDRIVE && item.path.isNotBlank())
                                    item.path.trimEnd('/') + "/" + item.name else null
                                SourceObservation("Linked · source available", stamp, verified = true, path = path)
                            }
                        }
                    }
                }
            }
            val currentSource = library.byId(id) ?: return@launch
            if (epoch != sourceEpoch || generation != session?.generation || currentSource.origin != entry.origin ||
                currentSource.sha256 != entry.sha256 ||
                currentSource.remote?.itemId != entry.remote?.itemId || currentSource.remote?.accountKey != entry.remote?.accountKey ||
                currentSource.local?.uri != entry.local?.uri) return@launch
            if (result.verified && entry.origin == WorkbookOrigin.ONEDRIVE) {
                val current = library.byId(id)
                current?.remote?.let { library.setRemote(id, it.copy(checkedAt = result.checkedAt, path = result.path ?: it.path), current.origin) }
                refreshSavedWorkbooks()
            }
            _ui.update { it.copy(sourceChecks = it.sourceChecks + (id to result)) }
            if (result.changed) showToast("Original changed. Open Source details to import a new copy.", ToastKind.INFO)
        }
    }

    fun chooseCloudSource(id: String) {
        val entry = library.byId(id) ?: return
        if (entry.origin != WorkbookOrigin.ONEDRIVE) return
        openOneDriveBrowser()
        relinkCloudTarget = id
        showToast("Choose the unchanged original to re-link this saved workbook.", ToastKind.INFO)
    }
    /** Explicit confirmation for legacy links, never automatic migration to the current account. */
    fun confirmSourceAccount(id: String) {
        val entry = library.byId(id) ?: return
        if (entry.origin != WorkbookOrigin.ONEDRIVE) return
        val remote = entry.remote ?: return
        if (remote.accountKey != null) return
        val session = BrowserAuthSessions.microsoft
        val identity = session.account ?: run {
            showToast("Sign in to the source account first.", ToastKind.INFO); return
        }
        val generation = session.generation
        val epoch = sourceEpoch
        viewModelScope.launch {
            val probed = oneDriveSource.probe(remote.itemId)
            if (generation != session.generation || epoch != sourceEpoch || library.byId(id)?.remote != remote) return@launch
            if (probed is RemoteResult.Ok && probed.value is RemoteState.Present) {
                library.setRemote(id, remote.copy(accountKey = identity.key, accountLabel = identity.label), entry.origin)
                refreshSavedWorkbooks()
                checkWorkbookSource(id)
            } else showToast("Could not verify this source in the selected account. Nothing was linked.", ToastKind.INFO)
        }
    }

    /** Only an explicit selection with identical bytes and a retained read grant can replace a link. */
    fun relinkLocalWorkbook(id: String, uri: Uri) {
        if (_ui.value.libraryBusy || uri.scheme != "content") return
        val entry = library.byId(id) ?: return
        if (entry.origin != WorkbookOrigin.LOCAL && entry.origin != WorkbookOrigin.GOOGLE_DRIVE) return
        _ui.update { it.copy(libraryBusy = true) }
        viewModelScope.launch {
            try {
                val message = withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val input = app.contentResolver.openInputStream(uri)
                        ?: return@withContext "Could not read the selected document. The previous link was kept."
                    val hash = WorkbookSourceStatus.documentHash(input, entry.sizeBytes)
                    if (hash == null || hash != entry.sha256)
                        return@withContext "Different content. Use Import a new version to keep both copies."
                    currentCoroutineContext().ensureActive()
                    val local = LocalWorkbookSource(app)
                    val source = local.capture(uri, WorkbookFiles.displayName(app, uri))
                    if (!source.retained) return@withContext "Read access could not be retained. The previous link was kept."
                    if (library.relinkDocument(entry, source, hash) == null) {
                        local.releaseIfUnused(source.uri, library.list())
                        return@withContext "Could not update the link. Reopen this workbook and try again."
                    }
                    entry.local?.let { local.releaseIfUnused(it.uri, library.list()) }
                    null
                }
                if (message != null) showToast(message, ToastKind.INFO)
                else {
                    showToast("Original file linked.", ToastKind.OK)
                    refreshSavedWorkbooks()
                    checkWorkbookSource(id)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { showToast("The original could not be linked. The saved copy is unchanged.", ToastKind.ERR) }
            finally { _ui.update { it.copy(libraryBusy = false) } }
        }
    }

    private fun useImportedWorkbookNow(id: String) {
        discardLensReturn()
        if (_ui.value.workbookLoading) return
        _ui.update { it.copy(workbookLoading = true) }
        viewModelScope.launch {
            try {
                val entry = library.byId(id) ?: error("That workbook is no longer saved.")
                val file = library.fileOf(entry)
                withContext(Dispatchers.IO) { openWorkbook(file).close() }
                staged = StagedWorkbook(file, entry.displayName, file.length(), entry.sha256, entryId = id)
                _ui.update { it.copy(
                    workbook = WorkbookUi(entry.displayName, Formatting.fileSize(file.length()), entry.launchKey()),
                    libraryOpen = true,
                    oneDrive = it.oneDrive.copy(imported = null, open = false),
                ) }
                openSavedWorkbook(id)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { showToast("The saved workbook could not be opened. Try importing it again.", ToastKind.ERR) }
            finally { _ui.update { it.copy(workbookLoading = false) } }
        }
    }

    fun refreshSavedWorkbooks() = refreshSavedWorkbooks(verifiedRecord = null)

    private fun refreshSavedWorkbooks(verifiedRecord: SavedWorkbook?) {
        val epoch = sourceEpoch
        val session = if (verifiedRecord?.origin == WorkbookOrigin.ONEDRIVE) BrowserAuthSessions.microsoft else null
        val generation = session?.generation
        viewModelScope.launch {
            val sizes = withContext(Dispatchers.IO) { library.bytes() to savedCacheBytes() }
            val list = withContext(Dispatchers.IO) { library.list() }
            // Never revive a receipt after a sign-out, re-link or newer source check.
            val record = verifiedRecord?.takeIf {
                epoch == sourceEpoch && generation == session?.generation && it.id !in sourceJobs
            }
            val observation = record?.verifiedRecordObservation(
                list.firstOrNull { it.id == record.id },
                session?.takeIf { it.state.value is AuthState.SignedIn }?.account?.key,
            )
            _ui.update { state ->
                val checks = if (record != null && observation != null && record.id !in state.sourceChecks)
                    state.sourceChecks + (record.id to observation) else state.sourceChecks
                state.copy(savedWorkbooks = list, libraryBytes = sizes.first, cacheBytes = sizes.second, sourceChecks = checks)
            }
        }
    }

    /** Import only reads the original. A later record update requires a separate review. */
    fun importWorkbook(uri: Uri, validateDocument: Boolean = false, activate: Boolean = false) {
        if (_ui.value.libraryBusy || (activate && _ui.value.workbookLoading)) return
        if (uri.scheme != "content") {
            showToast("Choose an Excel workbook in Android Files.", ToastKind.ERR)
            return
        }
        val fromPreview = comments.ui.value.open
        val originalId = _ui.value.openWorkbookId
        _ui.update { it.copy(libraryBusy = true) }
        viewModelScope.launch {
            val result = try { withContext(Dispatchers.IO) {
                val app = getApplication<Application>()
                val name = WorkbookFiles.displayName(app, uri)
                val input = app.contentResolver.openInputStream(uri)
                if (input == null) ImportResult.Rejected("The selected file could not be opened.")
                else input.use {
                    val local = LocalWorkbookSource(app)
                    val source = local.capture(uri, name)
                    try {
                        if (validateDocument) com.bookcovermatcher.data.DocumentWorkbookImport.import(it, name, app.cacheDir, library, source)
                        else library.importDocument(it, name, source)
                    } finally {
                        local.releaseIfUnused(source.uri, library.list())
                    }
                }
            } } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ImportResult.Rejected("The selected file could not be copied. Check the file provider and try again.")
            } finally {
                _ui.update { it.copy(libraryBusy = false) }
            }
            // Activate the entry just returned, never look it up by name. A duplicate already
            // linked elsewhere keeps its original source until an explicit, verified re-link.
            val saved = when (result) {
                is ImportResult.Added -> result.workbook
                is ImportResult.AlreadySaved -> result.workbook
                is ImportResult.Rejected -> null
            }
            if (activate && saved != null) {
                refreshSavedWorkbooks()
                if (fromPreview) {
                    if (comments.ui.value.open && _ui.value.openWorkbookId == originalId)
                        useImportedWorkbookNow(saved.id)
                } else if (_ui.value.libraryOpen) useImportedWorkbookNow(saved.id)
                else useSavedWorkbook(saved.id)
                return@launch
            }
            when (result) {
                is ImportResult.Added -> showToast("Saved \"${result.workbook.displayName}\".", ToastKind.OK)
                is ImportResult.AlreadySaved ->
                    showToast("Already saved as \"${result.workbook.displayName}\".", ToastKind.INFO)
                is ImportResult.Rejected -> showToast(result.message, ToastKind.ERR)
            }
            refreshSavedWorkbooks()
        }
    }

    /** Opens a saved copy in the comment/image preview and records the recency. */
    fun openSavedWorkbook(id: String) {
        discardLensReturn()
        val entry = library.byId(id) ?: run {
            showToast("That workbook is no longer saved.", ToastKind.ERR)
            refreshSavedWorkbooks()
            return
        }
        val file = library.fileOf(entry)
        if (!file.isFile) {
            showToast("The saved copy is missing; import the workbook again.", ToastKind.ERR)
            return
        }
        invalidateSourceChecks()
        _ui.update { it.copy(openWorkbookId = id) }
        library.touch(id)
        comments.open(file, entry.sha256, entry.displayName, importedAt = entry.importedAt)
        watchSummary(entry.id, entry.sha256)
        refreshSavedWorkbooks()
        checkWorkbookSource(id)
    }

    private var summaryJob: Job? = null

    /** Observe one preview only. Two library entries can have identical bytes. */
    private fun watchSummary(id: String?, sha256: String) {
        summaryJob?.cancel()
        summaryJob = null
        if (id == null) return
        summaryJob = viewModelScope.launch {
            val state = comments.ui.first { !it.open || it.sha256 != sha256 || !it.loading }
            if (!state.open || state.sha256 != sha256 || _ui.value.openWorkbookId != id) return@launch
            val analysis = state.analysis ?: return@launch
            library.setSummary(id, analysis.sheets.size, state.comments.size, analysis.images.size, sha256)
                ?: return@launch
            refreshSavedWorkbooks()
        }
    }

    fun renameSavedWorkbook(id: String, name: String) {
        val renamed = library.rename(id, name)
        showToast(if (renamed != null) "Renamed to \"${renamed.displayName}\"." else "The name cannot be empty.", ToastKind.INFO)
        refreshSavedWorkbooks()
    }

    fun setSavedWorkbookPinned(id: String, pinned: Boolean) {
        library.setPinned(id, pinned)
        refreshSavedWorkbooks()
    }

    /** Removes the library entry, its app-managed copy and that workbook's cached parse. */
    fun removeSavedWorkbook(id: String) {
        val entry = library.byId(id) ?: return
        val (entryRemoved, fileDeleted) = library.remove(id)
        if (entryRemoved) {
            discardLensReturn()
            invalidateSourceChecks()
            if (_ui.value.openWorkbookId == id) closeWorkbookComments()
            if (entry.launchKey() == prefs.launchWorkbookKey) saveLaunchKey(null)
            if (staged?.entryId == id) {
                staged = null
                memo = null
                lastRanked = emptyList()
                _ui.update { it.copy(workbook = null, results = ResultsUi.Initial) }
            }
            entry.local?.let { LocalWorkbookSource(getApplication()).releaseIfUnused(it.uri, library.list()) }
            CommentImageCache(commentsCacheDir).remove(entry.sha256)
        }
        val message = when {
            !entryRemoved -> "The workbook was already gone."
            fileDeleted -> "Removed \"${entry.displayName}\" and its saved copy."
            else -> "Removed the entry, but its copy could not be deleted."
        }
        showToast(message, if (entryRemoved && fileDeleted) ToastKind.OK else ToastKind.INFO)
        refreshSavedWorkbooks()
    }

    /** Clears regenerable caches only: saved workbook copies are untouched. */
    fun clearParseCaches() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                CommentImageCache(commentsCacheDir).clear()
                IndexCache(File(getApplication<Application>().cacheDir, "index")).clear()
            }
            showToast("Parsed caches cleared. Saved workbooks are untouched.", ToastKind.OK)
            refreshSavedWorkbooks()
        }
    }

    private fun savedCacheBytes(): Long {
        val app = getApplication<Application>()
        return dirSize(commentsCacheDir) + dirSize(File(app.cacheDir, "index"))
    }

    private fun dirSize(dir: File): Long {
        val files = dir.listFiles() ?: return 0L
        return files.sumOf { if (it.isFile) it.length() else dirSize(it) }
    }

    // =====================================================================================
    // OneDrive import (v2.6.0-dev.1 Phase 4)
    // =====================================================================================

    /**
     * Opens the OneDrive browser.
     *
     * The connectivity preflight happens before anything remote: the dialog opens with the offline
     * sentence instead of a spinner that will never resolve. Signing in is only started when the user
     * asks for it — opening the panel never pops an account prompt on its own.
     */
    fun openOneDriveBrowser() {
        relinkCloudTarget = null
        if (_ui.value.oneDrive.downloading) return
        _ui.update {
            it.copy(oneDrive = it.oneDrive.copy(open = true, error = null, canRetry = false, imported = null))
        }
        if (!connectivity.isUsableNow()) {
            failOneDrive(RemoteFailure.Offline)
            return
        }
        viewModelScope.launch {
            val seq = ++oneDriveSeq
            try {
                // Reading the cached account is local, and the result decides whether the panel asks for a
                // sign-in or lists the drive: no folder request is made without an account, so the user
                // never sees an authentication error they did not cause.
                runCatching { oneDriveAuth.refreshState() }
                val auth = oneDriveAuth.state.value
                val signedIn = auth.isUsable()
                _ui.update {
                    it.copy(
                        oneDrive = it.oneDrive.copy(
                            signedIn = signedIn,
                            accountLabel = labelOf(auth),
                        ),
                    )
                }
                if (signedIn) loadOneDrivePage(OneDriveBrowse.root(), appendPage = false)
            } finally {
                settleOneDrive(seq)
            }
        }
    }

    /** Closes the browser and stops whatever was in flight. A running download is cancelled. */
    fun closeOneDriveBrowser() {
        relinkCloudTarget = null
        // Advancing the sequence first means the cancelled job cannot write anything after this point.
        oneDriveSeq++
        oneDriveJob?.cancel()
        oneDriveJob = null
        // Closing the panel is also the way out of a sign-in whose browser never came back: cancel the
        // wait so `signingIn` cannot outlive the panel (v2.6.0-dev.1 crash-fix-5).
        signInJob?.cancel()
        signInJob = null
        _ui.update {
            it.copy(
                oneDrive = OneDriveUi(
                    // The account survives closing the panel; nothing else does.
                    signedIn = it.oneDrive.signedIn,
                    accountLabel = it.oneDrive.accountLabel,
                ),
            )
        }
    }

    /**
     * Starts the interactive sign-in. [activity] is the Activity the UI is running in — MSAL needs one to
     * launch the browser and receive the redirect; nothing else about the UI reaches this layer.
     */
    fun signInToOneDrive(activity: Activity?) {
        if (_ui.value.oneDrive.signingIn) return
        // The interactive flow launches a browser on the sign-in page, so it needs a usable network just
        // as much as a listing does (v2.6.0-dev.1 crash-fix-4). Without this preflight, tapping Sign in
        // with no network opened a Custom Tab on an unreachable page, MSAL never received a callback, and
        // the panel stayed in its signing-in state with nothing to act on.
        if (!connectivity.isUsableNow()) {
            _ui.update { it.copy(oneDrive = it.oneDrive.copy(signingIn = false)) }
            failOneDrive(RemoteFailure.Offline)
            return
        }
        _ui.update { it.copy(oneDrive = it.oneDrive.copy(signingIn = true, error = null, canRetry = false)) }
        signInJob = viewModelScope.launch {
            val seq = ++oneDriveSeq
            val result = try {
                oneDriveAuth.signIn(activity)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A broken sign-in is "still signed out", never a crash and never a token in a message.
                AuthState.SignedOut
            } finally {
                settleOneDrive(seq)
            }
            if (seq != oneDriveSeq) return@launch
            _ui.update {
                it.copy(
                    oneDrive = it.oneDrive.copy(
                        signingIn = false,
                        signedIn = result.isUsable(),
                        accountLabel = labelOf(result),
                    ),
                )
            }
            when {
                result.isUsable() -> loadOneDrivePage(OneDriveBrowse.root(), appendPage = false)
                // A cancelled sign-in has no failure to report: the panel simply still offers the button.
                // Only an account that exists but needs an interactive sign-in gets a message.
                else -> result.failureOrNull()?.let { failure -> failOneDrive(failure) }
            }
        }
    }

    fun signOutOfOneDrive() {
        records.forgetAccess()
        viewModelScope.launch {
            runCatching { oneDriveAuth.signOut() }
            _ui.update {
                it.copy(
                    oneDrive = it.oneDrive.copy(
                        signedIn = false,
                        accountLabel = null,
                        browse = OneDriveBrowse.root(),
                        error = null,
                        canRetry = false,
                        imported = null,
                    ),
                )
            }
        }
    }

    /** Enters a folder row. Only the folder's **id** is used; its name is display only. */
    fun openOneDriveFolder(folderId: String) {
        val state = _ui.value.oneDrive
        val folder = state.browse.folders.firstOrNull { it.id == folderId } ?: return
        if (state.busy || state.downloading) return
        loadOneDrivePage(OneDriveNavigation.into(state.browse, folder), appendPage = false)
    }

    /** Back to the parent folder. */
    fun oneDriveUp() {
        val state = _ui.value.oneDrive
        if (!state.browse.canGoUp || state.busy || state.downloading) return
        loadOneDrivePage(OneDriveNavigation.up(state.browse), appendPage = false)
    }

    /** The next page of the current folder. */
    fun loadMoreOneDrive() {
        val state = _ui.value.oneDrive
        val token = state.browse.nextPageToken ?: return
        if (state.busy || state.loadingMore || state.downloading) return
        loadOneDrivePage(state.browse, appendPage = true, pageToken = token)
    }

    /** Retry whatever failed last: the page that was being loaded. */
    fun retryOneDrive() {
        val state = _ui.value.oneDrive
        if (state.downloading) return
        loadOneDrivePage(state.browse, appendPage = false)
    }

    private fun loadOneDrivePage(browse: OneDriveBrowse, appendPage: Boolean, pageToken: String? = null) {
        oneDriveJob?.cancel()
        oneDriveJob = viewModelScope.launch {
            val seq = ++oneDriveSeq
            try {
                _ui.update {
                    it.copy(
                        oneDrive = it.oneDrive.copy(
                            browse = browse,
                            busy = !appendPage,
                            loadingMore = appendPage,
                            error = null,
                            canRetry = false,
                        ),
                    )
                }
                when (val listing = oneDriveSession.list(browse.folderId, pageToken)) {
                    is OneDriveListing.Loaded -> _ui.update { state ->
                        val next = if (appendPage) {
                            OneDriveNavigation.withNextPage(browse, listing.folders, listing.files, listing.nextPageToken)
                        } else {
                            OneDriveNavigation.withFirstPage(browse, listing.folders, listing.files, listing.nextPageToken)
                        }
                        state.copy(oneDrive = state.oneDrive.copy(browse = next, busy = false, loadingMore = false))
                    }
                    is OneDriveListing.Failed -> failOneDrive(listing.failure, stopBusy = true)
                }
            } finally {
                // A dropped connection, a cancellation or a failure all end here: no spinner is left behind.
                settleOneDrive(seq)
            }
        }
    }

    /**
     * Downloads the selected workbook and commits it into the saved-workbooks library.
     *
     * Only the item **id** matters; the display name is what the user sees. Progress is published while
     * the bytes stream, and Cancel stops the transfer — the temporary file is removed either way.
     */
    fun importOneDriveFile(itemId: String) {
        val state = _ui.value.oneDrive
        val selected = state.browse.files.firstOrNull { it.id == itemId } ?: return
        val item = selected.copy(path = state.browse.path.joinToString("/") { it.name } + "/" + selected.name)
        if (state.downloading || state.busy) return
        oneDriveJob?.cancel()
        oneDriveJob = viewModelScope.launch {
            val seq = ++oneDriveSeq
            _ui.update {
                it.copy(
                    oneDrive = it.oneDrive.copy(
                        error = null,
                        canRetry = false,
                        imported = null,
                        download = OneDriveDownloadUi(item.id, item.name, totalBytes = item.sizeBytes),
                    ),
                )
            }
            val outcome = try {
                oneDriveSession.importItem(item, relinkId = relinkCloudTarget) { progress ->
                    if (seq == oneDriveSeq) {
                        _ui.update { current ->
                            val shown = current.oneDrive.download ?: return@update current
                            current.copy(
                                oneDrive = current.oneDrive.copy(
                                    download = shown.copy(
                                        bytesWritten = progress.bytesWritten,
                                        totalBytes = progress.totalBytes ?: shown.totalBytes,
                                    ),
                                ),
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                settleOneDrive(seq)
            }
            if (seq != oneDriveSeq) return@launch
            when (outcome) {
                is OneDriveImportOutcome.Imported -> {
                    relinkCloudTarget = null
                    _ui.update {
                        it.copy(
                            oneDrive = it.oneDrive.copy(
                                imported = OneDriveImportedUi(
                                    outcome.workbookId,
                                    outcome.displayName,
                                    outcome.alreadySaved,
                                ),
                            ),
                        )
                    }
                    showToast(
                        if (outcome.alreadySaved) {
                            "Already saved as \"${outcome.displayName}\"."
                        } else {
                            "Saved \"${outcome.displayName}\" from OneDrive."
                        },
                        if (outcome.alreadySaved) ToastKind.INFO else ToastKind.OK,
                    )
                    refreshSavedWorkbooks()
                }
                OneDriveImportOutcome.Cancelled ->
                    showToast("Download cancelled. Nothing was saved.", ToastKind.INFO)
                is OneDriveImportOutcome.Failed -> failOneDrive(
                    outcome.failure,
                    // The library's own sentence when it refused the file; otherwise the
                    // download-specific wording, which names the file and says nothing was saved.
                    message = outcome.detail ?: RemoteNotices.forDownload(outcome.failure, item.name),
                )
            }
        }
    }

    /** Stops a download. The partial file is deleted by the downloader, not here. */
    fun cancelOneDriveDownload() {
        if (_ui.value.oneDrive.download == null) return
        // Advancing the sequence first means the cancelled job cannot write state after this point.
        oneDriveSeq++
        oneDriveJob?.cancel()
        oneDriveJob = null
        _ui.update { it.copy(oneDrive = it.oneDrive.settled()) }
    }

    /** `Use it now`: the existing saved-workbook flow, unchanged — the local copy is the source. */
    fun useOneDriveImportNow() {
        val imported = _ui.value.oneDrive.imported ?: return
        useImportedWorkbookNow(imported.workbookId)
    }

    /** Dismiss the "saved" panel without opening the workbook. */
    fun dismissOneDriveImport() {
        _ui.update { it.copy(oneDrive = it.oneDrive.copy(imported = null)) }
    }

    /**
     * Records a remote failure for the panel.
     *
     * [message] is used when the caller has better words than the taxonomy (the library's own sentence for
     * a refused file, or the download-specific wording that names the workbook).
     *
     * Two rules from Phase 6 live here:
     *
     *  * an authentication failure also clears [OneDriveUi.signedIn], so the panel goes back to its
     *    **Sign in** button — signing in is the action, and retrying the same request would fail again;
     *  * [OneDriveUi.canRetry] follows [isRetryable], so Retry appears for a bad moment (offline, timeout,
     *    dropped connection, throttled, 5xx) and never for a state the user has to change (sign-in, disk
     *    space, the file itself).
     */
    private fun failOneDrive(failure: RemoteFailure, stopBusy: Boolean = false, message: String? = null) {
        val needsSignIn = failure == RemoteFailure.AuthRequired || failure == RemoteFailure.AuthExpired
        _ui.update {
            it.copy(
                oneDrive = it.oneDrive.copy(
                    busy = if (stopBusy) false else it.oneDrive.busy,
                    loadingMore = if (stopBusy) false else it.oneDrive.loadingMore,
                    signedIn = if (needsSignIn) false else it.oneDrive.signedIn,
                    error = message ?: failure.message(),
                    canRetry = failure.isRetryable(),
                ),
            )
        }
    }

    /** Clears the in-flight flags of the OneDrive panel, unless a newer operation has taken over. */
    private fun settleOneDrive(seq: Long) {
        if (seq == oneDriveSeq) _ui.update { it.copy(oneDrive = it.oneDrive.settled()) }
    }

    /** Clears the in-flight flags of the rescan/update panel, unless a newer operation has taken over. */
    private fun settleRescan(seq: Long) {
        if (seq == rescanSeq) _ui.update { it.copy(remoteUpdate = it.remoteUpdate.settled()) }
    }

    private fun labelOf(state: AuthState): String? = when (state) {
        is AuthState.SignedIn -> state.label
        is AuthState.Expired -> state.label
        // A failed attempt has no account to label (v2.6.0-dev.1 crash-fix-4).
        is AuthState.Failed -> null
        AuthState.SignedOut -> null
    }

    // =====================================================================================
    // Remote rescan and update (v2.6.0-dev.1 Phase 5)
    // =====================================================================================

    /**
     * The Rescan action on the workbook screen.
     *
     * Reparse the saved bytes and compare retained Android Files links with their originals.
     * Google Picker checks require a separate user gesture. Legacy Drive links can be re-linked.
     * Only a verified OneDrive link may go through the Microsoft update session.
     */
    fun rescanOpenWorkbook() {
        val viewedId = _ui.value.openWorkbookId
        if (!_ui.value.remoteUpdate.canRescan) return
        if (rescanJob?.isActive == true) return

        val entry = viewedId?.let { id -> library.byId(id) }
        if (entry != null) checkWorkbookSource(entry.id, verifyContent = true)
        val remote = entry?.remote
        if (entry != null && entry.origin != WorkbookOrigin.LOCAL && !mayCheckSource(entry)) {
            comments.reload()
            showToast(sourceProblem(entry) ?: "Verify the source account first.", ToastKind.INFO)
            return
        }
        if (entry == null || entry.origin == WorkbookOrigin.LOCAL || remote == null) {
            // Local behaviour, unchanged.
            comments.reload()
            return
        }

        val seq = ++rescanSeq
        rescanJob = viewModelScope.launch {
            _ui.update { it.copy(remoteUpdate = it.remoteUpdate.copy(checking = true)) }
            val check = try {
                oneDriveUpdates.check(entry)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // An unexpected exception during a *check* is not a lost connection; saying so would send
                // the user back to their Wi-Fi settings (v2.6.0-dev.1 crash-fix-4).
                RemoteCheck.Failed(RemoteFailure.UnexpectedResponse)
            } finally {
                // Whatever happened — including a cancellation — the probe spinner goes away, and only the
                // operation that still owns the sequence is allowed to clear it.
                settleRescan(seq)
            }
            if (seq != rescanSeq) return@launch
            when (check) {
                is RemoteCheck.Unchanged -> {
                    oneDriveUpdates.recordUnchanged(entry, check.remote)
                    refreshSavedWorkbooks()
                    reloadLocalWorkbook()
                    showToast("Up to date with OneDrive.", ToastKind.OK)
                }
                is RemoteCheck.Changed -> {
                    // Nothing is downloaded and nothing is reloaded yet: the question comes first.
                    _ui.update {
                        it.copy(
                            remoteUpdate = it.remoteUpdate.copy(
                                offer = RemoteUpdateOffer(
                                    workbookId = entry.id,
                                    displayName = entry.displayName,
                                    remote = check.remote,
                                    text = RemoteUpdatePrompt.text(check.remote),
                                ),
                            ),
                        )
                    }
                }
                RemoteCheck.Missing -> {
                    reloadLocalWorkbook()
                    // Only a genuine NOT_FOUND / Missing reaches here, so the deletion wording is honest.
                    showToast("File unavailable (missing or inaccessible). The saved copy is unchanged.", ToastKind.INFO)
                }
                RemoteCheck.Unknown -> {
                    reloadLocalWorkbook()
                    showToast(RemoteNotices.UNKNOWN_CHECK, ToastKind.INFO)
                }
                is RemoteCheck.Failed -> {
                    reloadLocalWorkbook()
                    onCheckFailed(check.failure)
                }
            }
        }
    }

    /**
     * Reports a failed check in the words that fit a *rescan* (v2.6.0-dev.1 Phase 6).
     *
     * Two things happen beyond the message: an authentication failure also drops the panel's signed-in
     * state, so *From OneDrive* shows its **Sign in** button (the only place this build can sign in), and
     * the local copy has already been reloaded by the caller either way — a failed check never costs the
     * user their workbook.
     */
    private fun onCheckFailed(failure: RemoteFailure) {
        if (failure == RemoteFailure.AuthRequired || failure == RemoteFailure.AuthExpired) {
            _ui.update { it.copy(oneDrive = it.oneDrive.copy(signedIn = false)) }
        }
        showToast(RemoteNotices.forCheck(failure), ToastKind.ERR)
    }

    /** The existing local rescan path: same bytes, same hash, re-parsed from disk. */
    private fun reloadLocalWorkbook() = comments.reload()

    /**
     * The user accepted the update.
     *
     * The download, the validation and the install all happen behind [OneDriveUpdateSession]; the old copy
     * is only replaced once the new bytes are verified, and the workbook is then re-opened from the new
     * file under its **new** SHA-256 — which is what gives it its own cache key.
     */
    fun acceptRemoteUpdate() {
        val offer = _ui.value.remoteUpdate.offer ?: return
        // The offer itself is not "busy": only a probe or another download blocks this.
        if (_ui.value.remoteUpdate.busy) return
        if (rescanJob?.isActive == true) return
        val entry = library.byId(offer.workbookId) ?: run {
            _ui.update { it.copy(remoteUpdate = it.remoteUpdate.copy(offer = null)) }
            showToast("That workbook is no longer saved.", ToastKind.ERR)
            refreshSavedWorkbooks()
            return
        }

        if (!mayCheckSource(entry) || offer.remote.id != entry.remote?.itemId) {
            _ui.update { it.copy(remoteUpdate = it.remoteUpdate.copy(offer = null)) }
            showToast(sourceProblem(entry) ?: "Verify the source account first.", ToastKind.INFO)
            return
        }
        val seq = ++rescanSeq
        rescanJob = viewModelScope.launch {
            _ui.update {
                it.copy(
                    remoteUpdate = it.remoteUpdate.copy(
                        offer = null,
                        download = OneDriveDownloadUi(
                            offer.remote.id,
                            offer.remote.name,
                            totalBytes = offer.remote.sizeBytes,
                        ),
                    ),
                )
            }
            val outcome = try {
                oneDriveUpdates.apply(entry, offer.remote) { progress ->
                    if (seq == rescanSeq) {
                        _ui.update { current ->
                            val shown = current.remoteUpdate.download ?: return@update current
                            current.copy(
                                remoteUpdate = current.remoteUpdate.copy(
                                    download = shown.copy(
                                        bytesWritten = progress.bytesWritten,
                                        totalBytes = progress.totalBytes ?: shown.totalBytes,
                                    ),
                                ),
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                if (seq == rescanSeq) {
                    _ui.update { it.copy(remoteUpdate = it.remoteUpdate.settled()) }
                }
                throw e
            } finally {
                // No progress bar survives a terminal outcome, whatever the sequence says: `settled` only
                // touches the in-flight fields, and a superseded job cannot clear a newer one's spinner
                // because it does not own the sequence any more.
                settleRescan(seq)
            }
            // A superseded or cancelled attempt must not touch the workbook, whatever it returned.
            if (seq != rescanSeq) return@launch
            when (outcome) {
                is UpdateOutcome.Applied -> {
                    installUpdatedWorkbook(outcome.workbook)
                    refreshSavedWorkbooks()
                    showToast("Updated \"${outcome.workbook.displayName}\" from OneDrive.", ToastKind.OK)
                }
                is UpdateOutcome.SameContent -> {
                    // OneDrive's bytes matched ours; only the metadata moved, so nothing is re-opened.
                    refreshSavedWorkbooks()
                    reloadLocalWorkbook()
                    showToast("OneDrive's copy is the same; the saved copy was not changed.", ToastKind.INFO)
                }
                is UpdateOutcome.Rejected -> {
                    reloadLocalWorkbook()
                    showToast(outcome.message, ToastKind.ERR)
                }
                is UpdateOutcome.Failed -> {
                    reloadLocalWorkbook()
                    if (outcome.failure == RemoteFailure.AuthRequired ||
                        outcome.failure == RemoteFailure.AuthExpired
                    ) {
                        // Signing in again is the only way forward, and the panel is where that happens.
                        _ui.update { it.copy(oneDrive = it.oneDrive.copy(signedIn = false)) }
                    }
                    showToast(
                        RemoteNotices.forDownload(outcome.failure, offer.displayName),
                        ToastKind.ERR,
                    )
                }
                UpdateOutcome.Cancelled -> {
                    reloadLocalWorkbook()
                    showToast(RemoteNotices.CANCELLED_UPDATE, ToastKind.INFO)
                }
            }
        }
    }

    /** The user kept the current copy: nothing is downloaded, and only the check itself is recorded. */
    fun declineRemoteUpdate() {
        val offer = _ui.value.remoteUpdate.offer ?: return
        _ui.update { it.copy(remoteUpdate = it.remoteUpdate.copy(offer = null)) }
        library.byId(offer.workbookId)?.takeIf {
            mayCheckSource(it) && it.remote?.itemId == offer.remote.id
        }?.let { oneDriveUpdates.recordCheckedOnly(it, offer.remote) }
        refreshSavedWorkbooks()
        reloadLocalWorkbook()
        showToast("Kept the saved copy. The cloud version was not downloaded.", ToastKind.INFO)
    }

    /**
     * Stops an update download. The temporary file is the downloader's to delete, and nothing is
     * installed: the sequence is advanced *before* the cancel so the attempt cannot commit afterwards.
     */
    fun cancelRemoteUpdate() {
        if (_ui.value.remoteUpdate.download == null) return
        rescanSeq++
        rescanJob?.cancel()
        rescanJob = null
        _ui.update { it.copy(remoteUpdate = it.remoteUpdate.settled()) }
        reloadLocalWorkbook()
        showToast(RemoteNotices.CANCELLED_UPDATE, ToastKind.INFO)
    }

    /**
     * Makes a replaced workbook the open one: the staged copy, the header label and the comments preview
     * all move to the new file under its **new** SHA-256.
     *
     * Deliberately not `comments.reload()`: that re-parses the file under the *old* hash. Opening it with
     * the new one is what keeps the two versions' caches apart.
     */
    private fun installUpdatedWorkbook(entry: SavedWorkbook, preview: Boolean = true) {
        discardLensReturn()
        val file = library.fileOf(entry)
        staged = StagedWorkbook(file, entry.displayName, entry.sizeBytes, entry.sha256, entryId = entry.id)
        // Scan next uses the new bytes immediately, without starting a preview just to cancel it.
        if (!preview) closeWorkbookComments()
        _ui.update {
            it.copy(workbook = WorkbookUi(entry.displayName, Formatting.fileSize(entry.sizeBytes), entry.launchKey()),
                openWorkbookId = entry.id.takeIf { preview })
        }
        if (preview) {
            comments.open(file, entry.sha256, entry.displayName, importedAt = entry.importedAt)
            watchSummary(entry.id, entry.sha256)
        }
    }

    // =====================================================================================
    // Workbook comparison (v2.3.0)
    // =====================================================================================


    /** Ticks/untis a workbook for comparison; at most two distinct ids are kept. */
    fun toggleComparisonSelection(id: String) {
        _ui.update { state ->
            val current = state.comparison.selection
            val next = when {
                id in current -> current - id
                current.size >= 2 -> listOf(current[1], id)
                else -> current + id
            }
            state.copy(comparison = state.comparison.copy(selection = next, error = null))
        }
    }

    fun clearComparisonSelection() = _ui.update {
        it.copy(comparison = it.comparison.copy(selection = emptyList(), error = null, diff = null))
    }

    fun closeComparison() = _ui.update { it.copy(comparison = it.comparison.copy(open = false)) }

    /**
     * Parses both sides off the main thread (reusing each workbook's cached scan) and stores the diff.
     * A side that cannot be read is reported as a failure, never as zero counts.
     */
    fun runComparison() {
        val ids = _ui.value.comparison.selection
        if (ids.size != 2) {
            showToast("Pick two workbooks to compare.", ToastKind.INFO)
            return
        }
        val left = library.byId(ids[0])
        val right = library.byId(ids[1])
        if (left == null || right == null) {
            showToast("One of the selected workbooks is no longer saved.", ToastKind.ERR)
            refreshSavedWorkbooks()
            return
        }
        if (left.id == right.id) {
            showToast("Pick two different workbooks.", ToastKind.INFO)
            return
        }
        _ui.update {
            it.copy(comparison = it.comparison.copy(open = true, loading = true, error = null, diff = null))
        }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val leftMetrics = metricsOf(left)
                val rightMetrics = metricsOf(right)
                if (!leftMetrics.usable) {
                    "Left workbook (${left.displayName}): ${leftMetrics.failure}" to null
                } else if (!rightMetrics.usable) {
                    "Right workbook (${right.displayName}): ${rightMetrics.failure}" to null
                } else {
                    null to WorkbookComparison.compare(leftMetrics, rightMetrics)
                }
            }
            _ui.update { state ->
                state.copy(
                    comparison = state.comparison.copy(
                        loading = false,
                        error = outcome.first,
                        diff = outcome.second,
                    ),
                )
            }
        }
    }

    /** Scan (or reuse the cached scan), analyse, and reduce to comparable metrics. */
    private fun metricsOf(entry: com.bookcovermatcher.data.SavedWorkbook): WorkbookMetrics {
        val file = library.fileOf(entry)
        if (!file.isFile) {
            return WorkbookComparison.failure(
                entry.displayName, entry.originalName, entry.sha256,
                "the saved copy is missing; import the workbook again",
            )
        }
        return try {
            JavaZipSource(ZipFile(file)).use { zip ->
                val cache = CommentImageCache(commentsCacheDir)
                val model = cache.read(entry.sha256) ?: when (
                    val scanned = CommentImageScanner.scan(zip, entry.displayName, entry.sha256)
                ) {
                    is CommentScanResult.Success -> scanned.workbook.also { cache.write(it) }
                    is CommentScanResult.Failure -> return WorkbookComparison.failure(
                        entry.displayName, entry.originalName, entry.sha256, scanned.message,
                    )
                }
                val analysis = WorkbookAnalyzer.analyze(zip, model)
                val note = if (model.fromCache) "analysis reused from cache" else null
                WorkbookComparison.metrics(entry.displayName, entry.originalName, entry.sha256, model, analysis, note)
            }
        } catch (e: Exception) {
            WorkbookComparison.failure(
                entry.displayName, entry.originalName, entry.sha256,
                "could not be read: ${e.message ?: e.javaClass.simpleName}",
            )
        }
    }

    fun cancelMatch() {
        matchJob?.cancel()
    }

    /** "Link & Find Top 5". */
    fun findTopMatches() {
        if (_ui.value.isBusy) return

        if (_ui.value.target != null && targetEmbedding == null && embedder != null && !capturing) {
            val original = lastOriginalJpeg ?: return
            matchJob = viewModelScope.launch {
                setBusy("Preparing comparison", null)
                try {
                    val vector = withContext(Dispatchers.Default) {
                        codec.decodePhoto(original, AndroidImageCodec.OCR_MAX_EDGE)?.let { embedder?.embed(it) }
                    }
                    if (original === lastOriginalJpeg) targetEmbedding = vector
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    showToast("Could not prepare this image. Choose another cover.", ToastKind.ERR)
                } finally {
                    _ui.update { it.copy(busy = null) }
                }
                if (targetEmbedding != null) findTopMatches()
            }
            return
        }
        val query = targetEmbedding
        if (query == null) {
            showToast("Scan a book cover (or upload an image) first.", ToastKind.ERR)
            return
        }
        val workbook = staged
        if (workbook == null) {
            showToast("Choose an .xlsx or .xlsm spreadsheet first.", ToastKind.ERR)
            return
        }
        val rangeText = _ui.value.rangeText
        val range = try {
            CellRange.parse(rangeText)
        } catch (e: InvalidRangeException) {
            showToast(e.message ?: CellRange.ERROR_MESSAGE, ToastKind.ERR)
            return
        }
        val model = embedder
        if (model == null) {
            showToast("The image model is not loaded yet.", ToastKind.ERR)
            return
        }

        matchJob = viewModelScope.launch {
            setBusy("Reading spreadsheet", null)
            try {
                val catalog = withContext(Dispatchers.Default) { loadOrBuildCatalog(workbook, range, model) }
                if (catalog.size == 0) {
                    lastRanked = emptyList()
                    _ui.update { it.copy(results = ResultsUi.Empty) }
                    // The range is the likeliest reason a real workbook yields nothing: name it and say what
                    // to change, instead of only reporting the emptiness (QA defect UI-01).
                    showToast(
                        "No images found inside " + rangeText.trim().uppercase() +
                            ". Covers are usually in the title column of the catalogue — widen the range " +
                            "(e.g. A1:Z5000) if yours sits outside it.",
                        ToastKind.ERR,
                    )
                    return@launch
                }
                setBusy("Ranking", null)
                val ranked = withContext(Dispatchers.Default) { catalog.rank(query, Config.TOP_MATCHES) }
                lastRanked = ranked
                _ui.update {
                    it.copy(
                        results = ResultsUi.Ranked(ranked.mapIndexed { i, m -> toResultUi(i, m) }, catalog.size),
                        // A finished comparison is shown on the Workbook tab: the user just ran it, so
                        // its output must not land behind another tab. Switching later stays the user's
                        // choice and never triggers a new run.
                        searchTab = SearchResultsTab.WORKBOOK,
                    )
                }
                showToast("Compared against ${catalog.size} image(s).", ToastKind.OK)
            } catch (e: CancellationException) {
                showToast("Search cancelled.", ToastKind.INFO)
                throw e
            } catch (e: Exception) {
                showToast("Error: " + (e.message ?: e.toString()), ToastKind.ERR)
            } finally {
                _ui.update { it.copy(busy = null) }
            }
        }
    }

    private fun toResultUi(index: Int, m: RankedMatch) = ResultUi(
        rank = index + 1,
        cell = m.image.cell,
        source = m.image.source.label,
        cosine = m.cosine,
        percent = m.percent,
        level = m.level,
        thumbJpeg = m.image.thumbJpeg,
    )

    private fun setBusy(label: String, progress: Float?) = _ui.update { it.copy(busy = BusyUi(label, progress)) }

    /** Runs on a background dispatcher; honors cancellation between pictures. */
    private suspend fun loadOrBuildCatalog(workbook: StagedWorkbook, range: CellRange, model: OrtClipEmbedder): CatalogIndex {
        val key = CatalogIndexStore.cacheKey(
            workbookSha256 = workbook.sha256,
            rangeKey = "${range.r1}:${range.r2}:${range.c1}:${range.c2}",
            modelFingerprint = model.fingerprint,
            includeFloating = Config.EXTRACT_FLOATING_IMAGES,
        )
        memo?.let { if (it.first == key) return it.second }
        indexCache.get(key)?.let {
            memo = key to it
            return it
        }

        val ctx = currentCoroutineContext()
        val catalog = openWorkbook(workbook.file).use { zip ->
            CatalogBuilder(codec, model).build(
                zip = zip,
                range = range,
                onProgress = { done, total ->
                    val label = if (total == 0) "Extracting images" else "Embedding images $done/$total"
                    setBusy(label, if (total == 0) null else done.toFloat() / total)
                },
                checkCancelled = { ctx.ensureActive() },
            )
        }
        ctx.ensureActive()
        if (catalog.size > 0) {
            indexCache.put(key, catalog)
            memo = key to catalog
        }
        return catalog
    }

    private fun openWorkbook(file: File): JavaZipSource {
        val zip = try {
            JavaZipSource(ZipFile(file))
        } catch (e: IOException) {
            throw IllegalStateException("Not a valid .xlsx/.xlsm workbook.")
        }
        try {
            WorkbookImageExtractor.requireWorkbook(zip)
        } catch (e: Exception) {
            zip.close()
            throw e
        }
        return zip
    }

    // =====================================================================================
    // Phase 2 navigation
    // =====================================================================================

    /** Bottom navigation. Selecting a tab never writes, clears or resets saved data. */
    fun selectTab(tab: AppTab) {
        _ui.update { it.copy(tab = tab) }
        if (tab == AppTab.WISHLIST) refreshLibrary()
    }

    fun selectWishlistSection(section: WishlistSection) {
        _ui.update {
            it.copy(
                wishlistSection = section,
                folderDetail = null,
                sessionDetail = null,
                selection = null,
                batchTarget = null,
                batchDelete = null,
            )
        }
        refreshLibrary()
    }

    /**
     * Which Search list is open (workbook comparison / online results / this search's bookmarks).
     * Pure navigation: switching lists never cancels a request, clears a cache or touches saved data.
     */
    fun selectSearchTab(tab: SearchResultsTab) {
        _ui.update { it.copy(searchTab = tab) }
    }

    // =====================================================================================
    // Wishlist: folders  sessions  results, plus direct items
    // =====================================================================================

    /** Opens one folder and shows its sessions and the items saved directly into it. */
    fun openFolder(id: String) {
        viewModelScope.launch {
            val library = withContext(wishlistDispatcher) { wishlist.library() }
            val detail = buildFolderDetail(library, id) ?: return@launch
            _ui.update {
                it.copy(
                    wishlistSection = WishlistSection.FOLDERS,
                    sessionDetail = null,
                    folderDetail = detail,
                    selection = null,
                )
            }
        }
    }

    fun closeFolder() = _ui.update { it.copy(folderDetail = null, sessionDetail = null, selection = null) }

    /** Opens one session: its results, bookmarked ones first. */
    fun openSession(id: String) {
        viewModelScope.launch {
            val library = withContext(wishlistDispatcher) { wishlist.library() }
            val detail = buildSessionDetail(library, id) ?: return@launch
            _ui.update { it.copy(sessionDetail = detail, selection = null) }
        }
    }

    fun closeSession() = _ui.update { it.copy(sessionDetail = null, selection = null) }

    /**
     * `+ New folder`: opens the naming dialog **only**. The folder is created when the user saves a name
     * (see [commitRename]); cancelling leaves no folder and no record behind.
     */
    fun createFolder() {
        folderCreation.begin()
        if (!folderCreation.pending) return
        _ui.update {
            it.copy(renaming = RenameUi(recordId = "", currentName = "", title = "Name this folder", create = true))
        }
    }

    /** Save on the "Name this folder" dialog: validates, creates exactly once, refreshes, then closes. */
    private fun commitCreatedFolder(name: String) {
        if (name.isBlank()) {
            // Keep the dialog open: a nameless folder is never created.
            showToast("Type a name for the folder.", ToastKind.ERR)
            return
        }
        viewModelScope.launch {
            val created = try {
                folderCreation.confirm(name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast("Wishlist storage error \u2014 could not create the folder.", ToastKind.ERR)
                false
            }
            if (created) {
                _ui.update { it.copy(renaming = null) }
                showToast("Created \"" + name.trim() + "\".", ToastKind.OK)
            }
        }
    }

    fun requestRenameFolder(id: String) {
        val folder = _ui.value.folders.firstOrNull { it.id == id } ?: return
        if (folder.reserved) return
        _ui.update { it.copy(renaming = RenameUi(folder.id, folder.name, "Rename folder", RenameKind.FOLDER)) }
    }

    /**
     * The pencil on a result profile: exactly the folder flow (same dialog, same commit path), with the
     * session title as the current name. Works from the folder list and from an open session.
     */
    fun requestRenameSession(id: String) {
        val fromFolder = _ui.value.folderDetail?.sessions?.firstOrNull { it.id == id }
        val fromDetail = _ui.value.sessionDetail?.takeIf { it.id == id }
        val title = fromFolder?.title ?: fromDetail?.title ?: return
        _ui.update { it.copy(renaming = RenameUi(id, title, "Rename result profile", RenameKind.SESSION)) }
    }

    fun cancelRename() {
        if (_ui.value.renaming?.create == true) folderCreation.cancel()
        _ui.update { it.copy(renaming = null) }
    }

    /**
     * One commit path for both kinds, so validation and feedback cannot drift apart: the repository
     * trims the name and keeps the current one when the field is blank, exactly as it does for folders.
     */
    fun commitRename(id: String, name: String) {
        val dialog = _ui.value.renaming ?: return
        if (dialog.create) {
            // "Name this folder": creation happens here, never when the dialog opens.
            commitCreatedFolder(name)
            return
        }
        val kind = dialog.kind
        _ui.update { it.copy(renaming = null) }
        viewModelScope.launch {
            try {
                val renamed = withContext(wishlistDispatcher) {
                    when (kind) {
                        RenameKind.FOLDER -> wishlist.renameFolder(id, name)
                        RenameKind.SESSION -> wishlist.renameSession(id, name)
                    }
                }
                if (!renamed) {
                    showToast(
                        when (kind) {
                            RenameKind.FOLDER -> "That folder no longer exists."
                            RenameKind.SESSION -> "That result profile no longer exists."
                        },
                        ToastKind.ERR,
                    )
                    refreshLibrary()
                    return@launch
                }
                val effective = name.trim()
                if (kind == RenameKind.FOLDER) {
                    _ui.value.folderDetail?.let { detail ->
                        if (detail.id == id) {
                            _ui.update { it.copy(folderDetail = detail.copy(name = effective.ifEmpty { detail.name })) }
                        }
                    }
                } else {
                    // Immediate feedback; refreshLibrary() rebuilds the detail from storage anyway.
                    _ui.value.sessionDetail?.let { detail ->
                        if (detail.id == id) {
                            _ui.update { it.copy(sessionDetail = detail.copy(title = effective.ifEmpty { detail.title })) }
                        }
                    }
                }
                refreshLibrary()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast(
                    when (kind) {
                        RenameKind.FOLDER -> "Wishlist storage error \u2014 could not rename the folder."
                        RenameKind.SESSION -> "Wishlist storage error \u2014 could not rename the result profile."
                    },
                    ToastKind.ERR,
                )
            }
        }
    }

    // =====================================================================================
    // Saving: one offline session, one result profile, one item
    // =====================================================================================

    /**
     * v2.1.0's "Add to wishlist", restored correctly: the **whole matching operation** is saved as
     * one session inside a folder the user picks. It never creates a folder on its own, and the five
     * matches are not turned into five independently removable items.
     */
    fun saveOfflineSession() {
        if (targetEmbedding == null) {
            showToast("Scan a cover first.", ToastKind.ERR)
            return
        }
        val matches = lastRanked
        if (matches.isEmpty()) {
            showToast("Run Link & Find Top 5 before saving a session.", ToastKind.ERR)
            return
        }
        openPicker(
            mode = PickerMode.SAVE_SESSION,
            headline = "Save this scan as a session",
            drafts = matches.map { it.toDraft() },
            existingIds = emptyList(),
        )
    }

    /**
     * "Add result profile to wishlist": the whole result profile becomes **one session** in the chosen folder. The
     * user still chooses the destination and nothing is written until Confirm.
     *
     * The profile is everything the current scan produced:
     *
     *  * the offline top-5 ([lastRanked]);
     *  * the online platform results;
     *  * **every eligible reverse-image discovery candidate** — SauceNAO and IQDB alike, as of v2.5.0-dev.4. This is
     *    the aggregation fix: dev.3 stored the offline and platform halves and silently left discovery out, even when
     *    SauceNAO had done the work. Rejected candidates are excluded (the user said they are not the book) and
     *    dismissed ones are already gone from the list; a candidate whose picture could not be fetched is included,
     *    because the picture is not part of the decision.
     */
    fun addResultProfileToWishlist() {
        val discovery = storableDiscoveryCandidates()
        val drafts = buildList {
            lastRanked.forEach { add(it.toDraft()) }
            (online.ui.value.catalogue as? CatalogueUi.Found)?.items?.forEach { add(it.toDraft()) }
            discovery.forEach { add(it.toDraft()) }
        }.distinctBy { it.fingerprint }
        if (drafts.isEmpty()) {
            showToast(
                "Nothing to add yet \u2014 run \u201CLink & Find Top 5\u201D, an online search or a reverse-image search first.",
                ToastKind.ERR,
            )
            return
        }
        openPicker(
            mode = PickerMode.SAVE_RESULT_PROFILE,
            headline = "Add entire result profile to wishlist",
            drafts = drafts,
            existingIds = emptyList(),
        )
    }

    /** `Add to wishlist` on one result card: exactly that one item, into a folder the user picks. */
    fun addResultToWishlist(item: ProductResultUi) {
        openPicker(
            mode = PickerMode.ADD_ITEMS,
            headline = "Add ${item.title} to wishlist",
            drafts = listOf(item.toDraft()),
            existingIds = emptyList(),
        )
    }

    /** `Add to wishlist` on a saved bookmark  works with no scan, workbook or live search. */
    fun addSavedItemToWishlist(itemId: String) {
        val item = _ui.value.bookmarks.firstOrNull { it.id == itemId }
            ?: _ui.value.folderDetail?.directItems?.firstOrNull { it.id == itemId }
            ?: _ui.value.sessionDetail?.items?.firstOrNull { it.id == itemId }
        openPicker(
            mode = PickerMode.ADD_ITEMS,
            headline = "Add ${item?.title ?: "this bookmark"} to wishlist",
            drafts = emptyList(),
            existingIds = listOf(itemId),
        )
    }

    /** Opens the shared folder picker. Nothing is written until [confirmPicker]. */
    private fun openPicker(
        mode: PickerMode,
        headline: String,
        drafts: List<ItemDraft>,
        existingIds: List<String>,
    ) {
        viewModelScope.launch {
            val library = withContext(wishlistDispatcher) { wishlist.library() }
            val draftsByFingerprint = drafts.mapNotNull { draft -> library.itemByFingerprint(draft.fingerprint)?.id }
            val wantedIds = existingIds + draftsByFingerprint
            pickerMode = mode
            pickerDrafts = drafts
            pickerExistingIds = existingIds
            // Both save paths keep the original picture: an offline comparison profile
            // (SAVE_SESSION) and an online result profile (SAVE_RESULT_PROFILE). The row thumbnail is
            // the offline one's business; the original belongs to whatever cover was searched.
            pickerScanThumb = if (mode == PickerMode.SAVE_SESSION) _ui.value.target?.thumbJpeg else null
            pickerOriginal = lastOriginalJpeg
            pickerQuery = if (mode == PickerMode.SAVE_RESULT_PROFILE) {
                (online.ui.value.catalogue as? CatalogueUi.Found)?.query
                    ?: online.ui.value.query.trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val folders = library.profileFolders.map { folder ->
                PickerFolderUi(
                    id = folder.id,
                    name = folder.name,
                    itemCount = library.itemCount(folder.id),
                    alreadyContains = wantedIds.any { id ->
                        library.memberships.any { it.itemId == id && it.collectionId == folder.id }
                    },
                )
            }
            _ui.update {
                it.copy(picker = PickerUi(mode, headline, drafts.size + existingIds.size, folders, folders.firstOrNull()?.id))
            }
        }
    }

    fun closePicker() {
        pickerDrafts = emptyList()
        pickerExistingIds = emptyList()
        pickerScanThumb = null
        pickerOriginal = null
        pickerQuery = null
        _ui.update { it.copy(picker = null) }
    }

    /**
     * Applies the picker's pending work in one store write:
     *  * [PickerMode.SAVE_SESSION]/[PickerMode.SAVE_RESULT_PROFILE]  one new session;
     *  * [PickerMode.ADD_ITEMS]  direct folder memberships (one item, or a saved bookmark).
     *
     * A folder typed into the dialog is a genuine, explicit folder creation. Undo removes the
     * session/memberships it just created, never the folder.
     */
    fun confirmPicker(profileId: String?, newProfileName: String) {
        _ui.value.picker ?: return
        _ui.update { it.copy(picker = null) }
        val mode = pickerMode
        val drafts = pickerDrafts
        val existing = pickerExistingIds
        val scanThumb = pickerScanThumb
        val original = pickerOriginal
        val query = pickerQuery
        pickerDrafts = emptyList()
        pickerExistingIds = emptyList()
        pickerScanThumb = null
        pickerOriginal = null
        pickerQuery = null

        viewModelScope.launch {
            try {
                val outcome = withContext(wishlistDispatcher) {
                    val typedName = newProfileName.trim()
                    val folder: WishlistFolder = if (typedName.isNotEmpty()) {
                        wishlist.createFolder(typedName)
                    } else {
                        val picked = profileId ?: return@withContext null
                        wishlist.library().folder(picked)?.takeIf { !it.isReserved } ?: return@withContext null
                    }
                    when (mode) {
                        PickerMode.ADD_ITEMS -> {
                            var added = 0
                            var already = 0
                            val itemIds = ArrayList<String>()
                            if (drafts.isNotEmpty()) {
                                val report = wishlist.addDrafts(drafts, folder.id)
                                added += report.added
                                already += report.alreadyThere
                                itemIds.addAll(report.itemIds)
                            }
                            existing.forEach { id ->
                                if (wishlist.addExistingItemToFolder(id, folder.id)) {
                                    added++
                                    itemIds.add(id)
                                } else {
                                    already++
                                }
                            }
                            AddOutcome(folder.id, null, added, already, itemIds)
                        }
                        PickerMode.SAVE_SESSION, PickerMode.SAVE_RESULT_PROFILE -> {
                            if (drafts.isEmpty()) return@withContext null
                            val kind = when {
                                mode == PickerMode.SAVE_SESSION -> SessionKind.OFFLINE_MATCH
                                drafts.any { it.kind == ItemKind.WORKBOOK_MATCH } -> SessionKind.RESULT_PROFILE
                                else -> SessionKind.ONLINE_SEARCH
                            }
                            val report = wishlist.saveSession(
                                SessionDraft(
                                    folderId = folder.id,
                                    kind = kind,
                                    title = "",
                                    query = query,
                                    scanThumbJpeg = scanThumb,
                                    originalJpeg = original,
                                    results = drafts,
                                ),
                            )
                            AddOutcome(folder.id, report.sessionId, report.added, report.alreadyThere, report.itemIds)
                        }
                    }
                }
                if (outcome == null) {
                    showToast("Pick a folder first.", ToastKind.ERR)
                    return@launch
                }
                val library = withContext(wishlistDispatcher) { wishlist.library() }
                publish(library)
                val folderName = library.folder(outcome.folderId)?.name ?: "wishlist"
                showToast(
                    when {
                        outcome.added == 0 -> "Already in " + folderName + " (" + outcome.already + " item(s))."
                        outcome.already > 0 -> "Added " + outcome.added + " item(s) to " + folderName + " - " + outcome.already + " already there."
                        else -> "Added " + outcome.added + " item(s) to " + folderName + "."
                    },
                    if (outcome.added == 0) ToastKind.INFO else ToastKind.OK,
                )
                if (outcome.added > 0) {
                    lastAdd = LastAdd(outcome.folderId, outcome.sessionId, outcome.itemIds)
                    val what = if (outcome.sessionId != null) "Session added to " + folderName else "Added to " + folderName
                    showPrompt(outcome.sessionId ?: outcome.folderId, what)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidItemException) {
                showToast(e.message ?: "That item cannot be saved.", ToastKind.ERR)
            } catch (e: Exception) {
                showToast("Wishlist storage error - could not save.", ToastKind.ERR)
            }
        }
    }


    /** "Undo" on the green bar: removes exactly the session/memberships the add produced. */
    fun removePromptRecord() {
        val last = lastAdd
        lastAdd = null
        viewModelScope.launch {
            if (last != null) {
                try {
                    withContext(wishlistDispatcher) {
                        if (last.sessionId != null) {
                            wishlist.deleteSession(last.sessionId)
                        } else {
                            last.itemIds.forEach { wishlist.removeMembership(it, last.folderId) }
                        }
                    }
                    refreshLibrary()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    showToast("Wishlist storage error - could not undo.", ToastKind.ERR)
                }
            }
            showPrompt(null, "Removed from wishlist")
            hidePromptSoon(600)
        }
    }

    fun dismissPrompt() = hidePromptSoon(0)

    // -------------------------------------------------------------------------------------
    // Bookmarks (independent of folders and sessions)
    // -------------------------------------------------------------------------------------

    /** `Bookmark` on a result card: toggles membership in `Bookmarks` only, idempotently. */
    fun toggleBookmark(item: ProductResultUi) {
        viewModelScope.launch {
            try {
                val nowBookmarked = withContext(wishlistDispatcher) {
                    val library = wishlist.library()
                    val existing = library.itemByFingerprint(item.key)
                        ?: library.items.firstOrNull { it.url != null && it.url == item.detailUrl }
                    if (existing != null && library.isBookmarked(existing.id)) {
                        wishlist.removeBookmark(existing.id)
                        false
                    } else {
                        wishlist.bookmark(item.toDraft())
                        true
                    }
                }
                refreshLibrary()
                showToast(
                    if (nowBookmarked) "Bookmark added - saved in Bookmarks." else "Bookmark removed. Wishlist entries are untouched.",
                    if (nowBookmarked) ToastKind.OK else ToastKind.INFO,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast("Wishlist storage error - could not change the bookmark.", ToastKind.ERR)
            }
        }
    }

    /**
     * `Bookmark` on a saved result inside a result profile: the item itself gains the `Bookmarks`
     * membership, so the profile entry and the bookmark are two independent memberships of one item.
     *
     * Tapping again removes only the bookmark, mirroring [toggleBookmark] for live online results. The
     * profile keeps its entry in both directions, and no new item record or thumbnail is ever created.
     */
    fun toggleSavedItemBookmark(itemId: String) {
        viewModelScope.launch {
            try {
                val nowBookmarked = withContext(wishlistDispatcher) {
                    val library = wishlist.library()
                    val item = library.item(itemId) ?: return@withContext null
                    if (library.isBookmarked(item.id)) {
                        wishlist.removeBookmark(item.id)
                        false
                    } else if (wishlist.bookmarkExisting(item.id)) {
                        true
                    } else {
                        null
                    }
                }
                refreshLibrary()
                when (nowBookmarked) {
                    true -> showToast(
                        "Bookmark added \u2014 saved in Bookmarks. The profile entry is untouched.",
                        ToastKind.OK,
                    )
                    false -> showToast(
                        "Bookmark removed. The profile entry is untouched.",
                        ToastKind.INFO,
                    )
                    null -> showToast("That result can no longer be bookmarked.", ToastKind.ERR)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast("Wishlist storage error \u2014 could not change the bookmark.", ToastKind.ERR)
            }
        }
    }

    /**
     * `Bookmark all platform results`: every online (catalogue) result currently on screen into `Bookmarks`, one write.
     * A bookmark is not a wishlist entry, so this never opens the picker and never creates a folder. Reverse-image
     * discovery results are a different set and have their own action ([bookmarkAllDiscoveryResults]).
     */
    fun bookmarkAllResults() {
        val items = (online.ui.value.catalogue as? CatalogueUi.Found)?.items.orEmpty()
        if (items.isEmpty()) {
            showToast("No online results to bookmark yet.", ToastKind.ERR)
            return
        }
        viewModelScope.launch {
            try {
                val report = withContext(wishlistDispatcher) {
                    wishlist.bookmarkAll(items.map { it.toDraft() })
                }
                refreshLibrary()
                showToast(
                    when {
                        report.added == 0 -> "All ${report.alreadyThere} result(s) were already bookmarked."
                        report.alreadyThere > 0 -> "Bookmarked ${report.added} result(s) - ${report.alreadyThere} already there."
                        else -> "Bookmarked ${report.added} result(s) in Bookmarks."
                    },
                    if (report.added == 0) ToastKind.INFO else ToastKind.OK,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast("Wishlist storage error - could not bookmark the results.", ToastKind.ERR)
            }
        }
    }



    /**
     * `Bookmark` on one **discovery** card (SauceNAO or IQDB).
     *
     * The same contract as [toggleBookmark] for platform results: only the `Bookmarks` membership changes, the
     * wishlist is untouched in both directions, and the write is idempotent because the candidate's own key is the
     * item's identity. A result whose picture could not be fetched is bookmarked exactly the same way — the image is
     * decoration, not a precondition.
     */
    fun toggleDiscoveryBookmark(candidate: ReverseCandidateUi) {
        if (!DiscoveryDrafts.isStorable(candidate.title, candidate.productId, candidate.sourceUrl)) {
            showToast("That result has nothing to store (no title, id or link).", ToastKind.ERR)
            return
        }
        viewModelScope.launch {
            try {
                val nowBookmarked = withContext(wishlistDispatcher) {
                    val library = wishlist.library()
                    val existing = library.itemByFingerprint(DiscoveryDrafts.fingerprintOf(candidate.key))
                        ?: candidate.sourceUrl?.let { url ->
                            library.items.firstOrNull { it.url != null && it.url == url }
                        }
                    if (existing != null && library.isBookmarked(existing.id)) {
                        wishlist.removeBookmark(existing.id)
                        false
                    } else if (existing != null) {
                        // The item is already in the library: only its bookmark membership is added. Creating a new
                        // record here would duplicate a result the user already has.
                        wishlist.bookmarkExisting(existing.id)
                    } else {
                        wishlist.bookmark(candidate.toDraft())
                        true
                    }
                }
                refreshLibrary()
                showToast(
                    if (nowBookmarked) {
                        "Bookmark added \u2014 saved in Bookmarks (from ${candidate.providerLabel})."
                    } else {
                        "Bookmark removed. Wishlist entries are untouched."
                    },
                    if (nowBookmarked) ToastKind.OK else ToastKind.INFO,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast("Wishlist storage error \u2014 could not change the bookmark.", ToastKind.ERR)
            }
        }
    }

    /** `+ Wishlist` on one discovery card: exactly that result, into a profile the user chooses. */
    fun addDiscoveryToWishlist(candidate: ReverseCandidateUi) {
        if (!DiscoveryDrafts.isStorable(candidate.title, candidate.productId, candidate.sourceUrl)) {
            showToast("That result has nothing to store (no title, id or link).", ToastKind.ERR)
            return
        }
        openPicker(
            mode = PickerMode.ADD_ITEMS,
            headline = "Add ${candidate.title.ifBlank { "this discovery result" }} to wishlist",
            drafts = listOf(candidate.toDraft()),
            existingIds = emptyList(),
        )
    }

    /**
     * `Bookmark all discovery results`: every eligible reverse-image result on screen, in **one** write.
     *
     * Scope is the discovery section only — the platform search results above are a different set and have their own
     * action ([bookmarkAllResults]). Rejected cards are excluded (the user already said no) and dismissed ones are
     * gone from the list; repeated use adds nothing twice, because the store deduplicates by item identity.
     */
    fun bookmarkAllDiscoveryResults() {
        val candidates = storableDiscoveryCandidates()
        if (candidates.isEmpty()) {
            showToast("No discovery results to bookmark yet \u2014 search by this cover first.", ToastKind.ERR)
            return
        }
        val byProvider = candidates.groupingBy { it.providerLabel }.eachCount()
            .entries.sortedBy { it.key }
            .joinToString(" \u00B7 ") { "${it.key} ${it.value}" }
        viewModelScope.launch {
            try {
                val report = withContext(wishlistDispatcher) {
                    wishlist.bookmarkAll(candidates.map { it.toDraft() })
                }
                refreshLibrary()
                showToast(
                    when {
                        report.added == 0 -> "All ${report.alreadyThere} discovery result(s) were already bookmarked ($byProvider)."
                        report.alreadyThere > 0 ->
                            "Bookmarked ${report.added} discovery result(s) \u2014 ${report.alreadyThere} already there ($byProvider)."
                        else -> "Bookmarked ${report.added} discovery result(s) ($byProvider)."
                    },
                    if (report.added == 0) ToastKind.INFO else ToastKind.OK,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast(
                    "Wishlist storage error \u2014 none of the ${candidates.size} discovery result(s) were bookmarked.",
                    ToastKind.ERR,
                )
            }
        }
    }

    /** Discovery candidates the collection actions may act on, in list order. */
    private fun storableDiscoveryCandidates(): List<ReverseCandidateUi> =
        online.ui.value.reverse.candidates.filter { candidate ->
            DiscoveryDrafts.isEligible(candidate.decision) &&
                DiscoveryDrafts.isStorable(candidate.title, candidate.productId, candidate.sourceUrl)
        }



    /** The Bookmarks control drawer lives in the app state: switching ribbons keeps the choice. */
    fun toggleBookmarkPanel() = _ui.update { it.toggleBookmarkPanel() }

    fun openCustomBookmark() = _ui.update { it.copy(customBookmark = CustomBookmarkUi()) }

    /** Opens the same form for an existing bookmark, prefilled from the stored record. */
    fun openEditBookmark(itemId: String) {
        viewModelScope.launch {
            val item = withContext(wishlistDispatcher) { wishlist.library().items.firstOrNull { it.id == itemId } }
            if (item == null) {
                showToast("That bookmark no longer exists.", ToastKind.ERR)
                refreshLibrary()
                return@launch
            }
            if (!DistributionPolicy.showSavedItem(item.kind.name, item.provider)) {
                showToast("This catalogue bookmark is preserved but unavailable in this edition.", ToastKind.INFO)
                return@launch
            }
            _ui.update {
                it.copy(
                    customBookmark = CustomBookmarkUi(
                        editingId = item.id,
                        title = item.title,
                        url = item.url.orEmpty(),
                        artists = ArtistFields.rows(item.authors),
                        circle = item.circle.orEmpty(),
                        price = item.price.orEmpty(),
                        notes = item.description.orEmpty(),
                        imageName = item.thumbName,
                        originalImageName = item.thumbName,
                        imagePath = item.thumbName
                            ?.let { name -> wishlist.thumbFile(name) }
                            ?.takeIf { file -> file.isFile }
                            ?.absolutePath,
                    ),
                )
            }
        }
    }

    /** Cancel/dismiss: nothing is saved, and an image picked in this session is discarded. */
    fun closeCustomBookmark() {
        val form = _ui.value.customBookmark
        _ui.update { it.copy(customBookmark = null) }
        val staged = form?.imageName
        if (staged != null && staged != form.originalImageName) {
            viewModelScope.launch { withContext(Dispatchers.IO) { wishlist.discardThumb(staged) } }
        }
    }

    /**
     * Copies the picked image into app storage right away (so a temporary content URI is never relied
     * on). It is attached to the bookmark only when the form is saved; cancelling deletes it.
     */
    fun stageBookmarkImage(uri: Uri) {
        val form = _ui.value.customBookmark ?: return
        viewModelScope.launch {
            val staged = withContext(Dispatchers.IO) {
                val bytes = getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext null
                val format = MediaBytes.sniff(bytes) ?: return@withContext null
                if (format !in setOf("png", "jpeg", "gif", "bmp", "webp")) return@withContext null
                val name = wishlist.stageThumb(bytes, if (format == "jpeg") "jpg" else format)
                Triple(name, format, wishlist.thumbFile(name).absolutePath)
            }
            if (staged == null) {
                showToast("That image could not be read.", ToastKind.ERR)
                return@launch
            }
            val previous = form.imageName
            _ui.update { state ->
                val current = state.customBookmark ?: return@update state
                state.copy(
                    customBookmark = current.copy(
                        imageName = staged.first,
                        imagePath = staged.third,
                        clearImage = false,
                    ),
                )
            }
            if (previous != null && previous != form.originalImageName) {
                withContext(Dispatchers.IO) { wishlist.discardThumb(previous) }
            }
        }
    }

    /** Removes the image from the form (a stored image is cleared only when the form is saved). */
    fun clearBookmarkImage() {
        val form = _ui.value.customBookmark ?: return
        val staged = form.imageName?.takeIf { it != form.originalImageName }
        _ui.update {
            it.copy(
                customBookmark = form.copy(
                    imageName = null,
                    imagePath = null,
                    clearImage = form.originalImageName != null,
                ),
            )
        }
        if (staged != null) viewModelScope.launch { withContext(Dispatchers.IO) { wishlist.discardThumb(staged) } }
    }

    /**
     * Save for both creation and editing. Validation is field-level and in visual order; a repeat tap
     * while a save is running is ignored, and editing updates the existing record (same id).
     */
    fun saveCustomBookmark(
        title: String,
        url: String,
        artists: List<String>,
        circle: String,
        description: String,
        price: String,
    ) {
        val form = _ui.value.customBookmark ?: return
        if (form.saving) return
        val errors = BookmarkForm.validate(title, url)
        if (errors.isNotEmpty()) {
            _ui.update { it.copy(customBookmark = form.copy(fieldErrors = errors, error = errors.values.first())) }
            return
        }
        _ui.update { it.copy(customBookmark = form.copy(saving = true, fieldErrors = emptyMap(), error = null)) }
        viewModelScope.launch {
            try {
                val draft = ItemDraft(
                    kind = ItemKind.MANUAL_BOOKMARK,
                    title = title.trim(),
                    url = url.trim(),
                    authors = ArtistFields.values(artists),
                    circle = circle,
                    description = description,
                    price = price,
                    matchType = MatchType.MANUAL,
                    matchTypeVerified = false,
                )
                val editingId = form.editingId
                val imageChanged = form.imageName != form.originalImageName
                withContext(wishlistDispatcher) {
                    if (editingId == null) {
                        val report = wishlist.bookmark(draft)
                        if (form.imageName != null) {
                            report.itemIds.firstOrNull()?.let { id ->
                                wishlist.updateBookmark(id, draft, thumbName = form.imageName)
                            }
                        }
                    } else {
                        wishlist.updateBookmark(
                            itemId = editingId,
                            draft = draft,
                            thumbName = if (imageChanged) form.imageName else null,
                            clearThumb = imageChanged && form.imageName == null,
                        )
                    }
                }
                _ui.update {
                    it.copy(
                        customBookmark = null,
                        tab = AppTab.WISHLIST,
                        wishlistSection = WishlistSection.BOOKMARKS,
                    )
                }
                refreshLibrary()
                showToast(if (editingId == null) "Bookmark created." else "Bookmark updated.", ToastKind.OK)
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidItemException) {
                val again = BookmarkForm.validate(title, url)
                _ui.update {
                    it.copy(
                        customBookmark = form.copy(
                            saving = false,
                            fieldErrors = again,
                            error = e.message ?: again.values.firstOrNull(),
                        ),
                    )
                }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(customBookmark = form.copy(saving = false, error = "Could not save the bookmark."))
                }
                showToast("Wishlist storage error - could not save.", ToastKind.ERR)
            }
        }
    }


    // -------------------------------------------------------------------------------------
    // Removal
    // -------------------------------------------------------------------------------------

    fun requestDeleteFolder(id: String) {
        val folder = _ui.value.folders.firstOrNull { it.id == id } ?: return
        if (folder.reserved) return
        _ui.update { it.copy(pendingDelete = PendingDeleteUi(DeleteKind.FOLDER, id, folder.name)) }
    }

    fun requestDeleteSession(id: String) {
        val fromFolder = _ui.value.folderDetail?.sessions?.firstOrNull { it.id == id }
        val fromDetail = _ui.value.sessionDetail?.takeIf { it.id == id }
        val title = fromFolder?.title ?: fromDetail?.title ?: return
        _ui.update { it.copy(pendingDelete = PendingDeleteUi(DeleteKind.SESSION, id, title)) }
    }

    fun requestDeleteBookmark(itemId: String) {
        val item = _ui.value.bookmarks.firstOrNull { it.id == itemId } ?: return
        _ui.update { it.copy(pendingDelete = PendingDeleteUi(DeleteKind.BOOKMARK, itemId, item.title)) }
    }

    /** An item leaves one folder; `Bookmarks` and every other folder keep their memberships. */
    fun requestRemoveFromFolder(itemId: String, folderId: String) {
        val item = _ui.value.folderDetail?.directItems?.firstOrNull { it.id == itemId } ?: return
        _ui.update { it.copy(pendingDelete = PendingDeleteUi(DeleteKind.MEMBERSHIP, itemId, item.title, folderId)) }
    }

    fun cancelDelete() = _ui.update { it.copy(pendingDelete = null) }

    fun confirmDelete() {
        val target = _ui.value.pendingDelete ?: return
        _ui.update { it.copy(pendingDelete = null) }
        viewModelScope.launch {
            try {
                withContext(wishlistDispatcher) {
                    when (target.kind) {
                        DeleteKind.FOLDER -> wishlist.deleteFolder(target.id)
                        DeleteKind.SESSION -> wishlist.deleteSession(target.id)
                        DeleteKind.BOOKMARK -> wishlist.removeBookmark(target.id)
                        DeleteKind.MEMBERSHIP -> target.collectionId?.let { wishlist.removeMembership(target.id, it) }
                    }
                }
                if (target.kind == DeleteKind.FOLDER && _ui.value.folderDetail?.id == target.id) {
                    _ui.update { it.copy(folderDetail = null, sessionDetail = null) }
                }
                if (target.kind == DeleteKind.SESSION) {
                    _ui.update {
                        it.copy(
                            sessionDetail = null,
                            folderDetail = it.folderDetail?.copy(
                                sessions = it.folderDetail.sessions.filterNot { s -> s.id == target.id },
                            ),
                        )
                    }
                }
                if (target.kind == DeleteKind.MEMBERSHIP) {
                    _ui.update {
                        it.copy(
                            folderDetail = it.folderDetail?.copy(
                                directItems = it.folderDetail.directItems.filterNot { item -> item.id == target.id },
                            ),
                        )
                    }
                }
                refreshLibrary()
                showToast(
                    when (target.kind) {
                        DeleteKind.FOLDER -> "Folder deleted. Shared items stay in their other folders."
                        DeleteKind.SESSION -> "Session deleted. Bookmarks and other sessions are untouched."
                        DeleteKind.BOOKMARK -> "Bookmark removed. Wishlist entries are untouched."
                        DeleteKind.MEMBERSHIP -> "Removed from this folder."
                    },
                    ToastKind.INFO,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showToast("Wishlist storage error - could not delete.", ToastKind.ERR)
            }
        }
    }

    // -------------------------------------------------------------------------------------
    // Multi-selection and batch actions
    //
    // Selection is navigation state, never stored data: entering it writes nothing, leaving it
    // writes nothing, and every batch is one repository call that writes once (or not at all).
    // -------------------------------------------------------------------------------------

    /** Enters selection mode for one list. Nothing is written until an action is confirmed. */
    fun startSelection(kind: BatchKind, containerId: String? = null) {
        _ui.update {
            it.copy(
                selection = SelectionUi(kind, SelectionLogic.clear(), containerId),
                batchTarget = null,
                batchDelete = null,
            )
        }
    }

    /**
     * Long-press entry point: starts selection mode for this list *and* selects the held row, so a
     * long-press is a one-step way in and never opens the item by accident.
     */
    fun startSelectionWith(kind: BatchKind, id: String, containerId: String? = null) {
        val current = _ui.value.selection
        if (current != null && current.kind == kind && current.containerId == containerId) {
            toggleSelected(id)
            return
        }
        _ui.update {
            it.copy(
                selection = SelectionUi(kind, setOf(id), containerId),
                batchTarget = null,
                batchDelete = null,
            )
        }
    }

    fun toggleSelected(id: String) {
        _ui.update { state ->
            val selection = state.selection ?: return@update state
            state.copy(selection = selection.copy(ids = SelectionLogic.toggle(selection.ids, id)))
        }
    }

    /** Selects exactly what this screen shows, so "All" can never select an invisible row. */
    fun selectAllVisible() {
        val state = _ui.value
        val selection = state.selection ?: return
        val visible = when (selection.kind) {
            BatchKind.FOLDERS -> state.folders.map { it.id }
            BatchKind.BOOKMARKS -> state.bookmarks.map { it.id }
            BatchKind.SESSIONS -> state.folderDetail?.sessions?.map { it.id }.orEmpty()
            BatchKind.ITEMS -> state.folderDetail?.directItems?.map { it.id }.orEmpty()
            BatchKind.SESSION_ITEMS ->
                state.sessionDetail?.items?.filterNot { it.comparisonOnly }?.map { it.id }.orEmpty()
        }
        _ui.update { it.copy(selection = selection.copy(ids = SelectionLogic.selectAll(visible))) }
    }

    fun clearSelection() = _ui.update { it.copy(selection = it.selection?.copy(ids = SelectionLogic.clear())) }

    /** Leaves selection mode, dropping any pending action. Never touches saved data. */
    fun exitSelection() = _ui.update { it.copy(selection = null, batchTarget = null, batchDelete = null) }

    /** Copy: folder copies need no target (they stay where they are), everything else picks one. */
    fun requestBatchCopy() = openBatchTarget(BatchAction.COPY)

    /** Move: only offered for sessions, folder items and session results. */
    fun requestBatchMove() = openBatchTarget(BatchAction.MOVE)

    private fun openBatchTarget(action: BatchAction) {
        val selection = _ui.value.selection ?: return
        if (!selection.active) {
            showToast("Select at least one ${SelectionLogic.noun(selection.kind)} first.", ToastKind.INFO)
            return
        }
        if (action == BatchAction.MOVE && !SelectionLogic.canMove(selection.kind)) {
            // The UI hides Move for these lists; this guard keeps a stale click from doing the wrong
            // thing (a folder "move" would otherwise become a copy).
            showToast("Move is not available for ${SelectionLogic.noun(selection.kind)}.", ToastKind.INFO)
            return
        }
        if (selection.kind == BatchKind.FOLDERS) {
            // A folder has no parent in this model, so a folder copy needs no destination.
            runBatch(action, selection.kind, selection.ids.toList(), selection.containerId, null)
            return
        }
        val folders = _ui.value.folders
        if (folders.isEmpty()) {
            showToast("Create a wishlist folder first.", ToastKind.ERR)
            return
        }
        val verb = if (action == BatchAction.MOVE) "Move" else "Copy"
        _ui.update {
            it.copy(
                batchTarget = BatchTargetUi(
                    action = action,
                    kind = selection.kind,
                    ids = selection.ids.toList(),
                    containerId = selection.containerId,
                    title = "$verb ${selection.count} ${SelectionLogic.noun(selection.kind)} to",
                    folders = folders.map { folder -> PickerFolderUi(folder.id, folder.name, folder.itemCount, false) },
                    defaultFolderId = folders.firstOrNull { folder ->
                        action != BatchAction.MOVE || folder.id != selection.containerId
                    }?.id,
                ),
            )
        }
    }

    fun cancelBatchTarget() = _ui.update { it.copy(batchTarget = null) }

    fun confirmBatchTarget(folderId: String) {
        val target = _ui.value.batchTarget ?: return
        _ui.update { it.copy(batchTarget = null) }
        runBatch(target.action, target.kind, target.ids, target.containerId, folderId)
    }

    /** Asks before anything destructive; the dialog states the count and the exact scope. */
    fun requestBatchDelete() {
        val selection = _ui.value.selection ?: return
        if (!selection.active) {
            showToast("Select at least one item first.", ToastKind.INFO)
            return
        }
        val n = selection.count
        val (title, detail) = when (selection.kind) {
            BatchKind.FOLDERS -> "Delete $n folder(s)?" to
                "Their sessions and saved items go with them. Bookmarked items and items in other folders stay."
            BatchKind.SESSIONS -> "Delete $n session(s)?" to
                "Their results are removed with them. Bookmarks and other sessions are untouched."
            BatchKind.BOOKMARKS -> "Remove $n bookmark(s)?" to
                "Only the bookmark is removed. Wishlist folders and sessions keep their copy."
            BatchKind.ITEMS -> "Remove $n item(s) from this folder?" to
                "The bookmark and any other folder membership stay."
            BatchKind.SESSION_ITEMS -> "Remove $n result(s) from this session?" to
                "Bookmarks and folder memberships stay. Comparison rows are never removed one by one."
        }
        _ui.update {
            it.copy(
                batchDelete = BatchDeleteUi(
                    kind = selection.kind,
                    ids = selection.ids.toList(),
                    containerId = selection.containerId,
                    title = title,
                    detail = detail,
                ),
            )
        }
    }

    fun cancelBatchDelete() = _ui.update { it.copy(batchDelete = null) }

    fun confirmBatchDelete() {
        val pending = _ui.value.batchDelete ?: return
        _ui.update { it.copy(batchDelete = null) }
        runBatch(BatchAction.DELETE, pending.kind, pending.ids, pending.containerId, null)
    }

    /**
     * Runs one batch and then re-reads the store, so the screen always shows what was actually
     * persisted - a partial failure cannot leave the UI ahead of the file. [targetFolderId] is null
     * for a delete and for a folder copy (which needs no destination).
     */
    private fun runBatch(
        action: BatchAction,
        kind: BatchKind,
        ids: List<String>,
        containerId: String?,
        targetFolderId: String?,
    ) {
        viewModelScope.launch {
            try {
                val report = withContext(wishlistDispatcher) {
                    executeBatch(action, kind, ids, containerId, targetFolderId)
                }
                _ui.update { it.copy(selection = null, batchTarget = null, batchDelete = null) }
                refreshLibrary()
                showToast(batchMessage(action, kind, report), batchToastKind(report))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update { it.copy(selection = null, batchTarget = null, batchDelete = null) }
                refreshLibrary()
                showToast("Wishlist storage error \u2014 nothing was changed.", ToastKind.ERR)
            }
        }
    }

    private fun executeBatch(
        action: BatchAction,
        kind: BatchKind,
        ids: List<String>,
        containerId: String?,
        targetFolderId: String?,
    ): BatchReport {
        val folder = targetFolderId.orEmpty()
        val container = containerId.orEmpty()
        if (action == BatchAction.DELETE) {
            return when (kind) {
                BatchKind.FOLDERS -> wishlist.deleteFolders(ids)
                BatchKind.SESSIONS -> wishlist.deleteSessions(ids)
                BatchKind.BOOKMARKS -> wishlist.deleteBookmarks(ids)
                BatchKind.ITEMS -> wishlist.removeItemsFromFolder(ids, container)
                BatchKind.SESSION_ITEMS -> wishlist.removeSessionEntries(ids, container)
            }
        }
        return when (kind) {
            BatchKind.FOLDERS -> wishlist.copyFolders(ids)
            BatchKind.BOOKMARKS -> wishlist.copyItemsToFolder(ids, folder)
            BatchKind.SESSIONS ->
                if (action == BatchAction.MOVE) {
                    wishlist.moveSessionsToFolder(ids, folder)
                } else {
                    wishlist.copySessionsToFolder(ids, folder)
                }
            BatchKind.ITEMS ->
                if (action == BatchAction.MOVE) {
                    wishlist.moveItemsToFolder(ids, container, folder)
                } else {
                    wishlist.copyItemsToFolder(ids, folder)
                }
            BatchKind.SESSION_ITEMS ->
                if (action == BatchAction.MOVE) {
                    wishlist.moveSessionEntries(ids, container, folder)
                } else {
                    wishlist.copySessionEntries(ids, container, folder)
                }
        }
    }

    private fun batchNoun(kind: BatchKind): String = SelectionLogic.noun(kind)

    private fun batchMessage(action: BatchAction, kind: BatchKind, report: BatchReport): String {
        val verb = when (action) {
            BatchAction.COPY -> "Copied"
            BatchAction.MOVE -> "Moved"
            BatchAction.DELETE -> "Removed"
        }
        val base = "$verb ${report.changed} ${batchNoun(kind)}."
        val skipped = if (report.skipped > 0) {
            " ${report.skipped} skipped (already there, or read-only comparison rows)."
        } else {
            ""
        }
        val failed = if (report.failed > 0) " ${report.failed} failed." else ""
        val reason = report.message?.let { " $it" }.orEmpty()
        return base + reason + skipped + failed
    }

    private fun batchToastKind(report: BatchReport): ToastKind = when {
        report.failed > 0 -> ToastKind.ERR
        report.changed == 0 -> ToastKind.INFO
        else -> ToastKind.OK
    }

    /** "Clear session cache": temporary online results only - never a bookmark or wishlist item. */
    fun clearSessionCache() {
        discardLensReturn()
        online.clearSession()
        refreshLibrary()
    }

    private class AddOutcome(
        val folderId: String,
        val sessionId: String?,
        val added: Int,
        val already: Int,
        val itemIds: List<String>,
    )

    private class LastAdd(val folderId: String, val sessionId: String?, val itemIds: List<String>)



    // -------------------------------------------------------------------------------------
    // Reading and publishing the store
    // -------------------------------------------------------------------------------------

    private fun refreshLibrary() {
        viewModelScope.launch {
            try {
                publish(withContext(wishlistDispatcher) { wishlist.library() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // an unreadable store simply shows as empty; the file is kept for recovery
            }
        }
    }

    /**
     * Publishes the store. Profiles, the `Bookmarks` collection and the per-result indicators all
     * come from this one read, so the counts, the lists and the badges cannot disagree.
     */
    /**
     * Publishes the store. Folders, their sessions, the `Bookmarks` folder and the per-result
     * indicators all come from this one read, so the counts, the lists and the badges cannot
     * disagree. The currently open folder/session is rebuilt too, so a delete cannot leave a stale
     * screen behind.
     */
    private fun publish(library: Library) {
        val folderCards = library.profileFolders.map { folder ->
            FolderUi(
                id = folder.id,
                name = folder.name,
                sessionCount = library.sessionCount(folder.id),
                itemCount = library.itemCount(folder.id),
                cover = library.itemsInFolder(folder.id).firstNotNullOfOrNull { thumbFile(it) },
                reserved = false,
            )
        }
        val detail = _ui.value.folderDetail?.let { open -> buildFolderDetail(library, open.id) }
        val sessionDetail = _ui.value.sessionDetail?.let { open -> buildSessionDetail(library, open.id) }
        val bookmarkCards = library.bookmarkedItems().map { item -> item.toUi(library) }
        // A selection must never outlive the rows it points at: after a delete, a move or a refresh,
        // ids that are no longer visible are dropped here, so no action can target an invisible row.
        val liveSelection = _ui.value.selection?.let { selection ->
            val visible = when (selection.kind) {
                BatchKind.FOLDERS -> folderCards.map { it.id }
                BatchKind.BOOKMARKS -> bookmarkCards.map { it.id }
                BatchKind.SESSIONS -> detail?.sessions?.map { it.id }.orEmpty()
                BatchKind.ITEMS -> detail?.directItems?.map { it.id }.orEmpty()
                BatchKind.SESSION_ITEMS ->
                    sessionDetail?.items?.filterNot { it.comparisonOnly }?.map { it.id }.orEmpty()
            }
            selection.copy(ids = SelectionLogic.reconcile(selection.ids, SelectionLogic.eligible(selection.kind, visible)))
        }
        _ui.update {
            it.copy(
                folders = folderCards,
                unfiledSessions = library.unfiledSessions().map { session -> session.toUi(library) },
                bookmarks = bookmarkCards,
                folderDetail = detail,
                sessionDetail = sessionDetail,
                selection = liveSelection,
                bookmarkedKeys = library.items.filter { item -> library.isBookmarked(item.id) }
                    .map { item -> item.fingerprint }.toSet(),
                wishlistedKeys = library.items.filter { item -> library.isWishlisted(item.id) }
                    .map { item -> item.fingerprint }.toSet(),
            )
        }
    }

    private fun buildFolderDetail(library: Library, id: String): FolderDetailUi? {
        val folder = library.folder(id) ?: return null
        if (folder.isReserved) return null
        return FolderDetailUi(
            id = folder.id,
            name = folder.name,
            sessions = library.sessionsIn(folder.id).map { session -> session.toUi(library) },
            directItems = library.directItems(folder.id).map { item -> item.toUi(library) },
        )
    }

    private fun buildSessionDetail(library: Library, id: String): SessionDetailUi? {
        val session = library.session(id) ?: return null
        val items = library.sessionItems(id)
        val bookmarked = items.count { library.isBookmarked(it.id) }
        val meta = buildString {
            append(Formatting.timestamp(session.createdAtMillis))
            append(" \u00B7 ").append(items.size).append(" result(s)")
            if (bookmarked > 0) append(" \u00B7 ").append(bookmarked).append(" bookmarked first")
        }
        return SessionDetailUi(
            id = session.id,
            folderId = session.folderId,
            title = session.title,
            kindLabel = session.kind.label(),
            meta = meta,
            query = session.query,
            items = items.map { item -> item.toUi(library) },
            comparisonOnly = session.kind == SessionKind.OFFLINE_MATCH,
            // The saved original picture, shown at the top of the opened profile. Null for a profile
            // saved before v2.5.0 or for one that never had a source image: the screen then explains
            // itself instead of showing a thumbnail in its place.
            original = session.originalImageName?.let { name ->
                wishlist.originalFile(name).takeIf { it.isFile }
            },
        )
    }

    private fun SearchSession.toUi(library: Library): SessionUi {
        val items = library.sessionItems(id)
        val bookmarked = items.count { library.isBookmarked(it.id) }
        val meta = buildString {
            append(Formatting.timestamp(createdAtMillis))
            append(" \u00B7 ").append(items.size).append(" result(s)")
            if (bookmarked > 0) append(" \u00B7 ").append(bookmarked).append(" bookmarked")
        }
        return SessionUi(
            id = id,
            title = title,
            kind = kind,
            kindLabel = kind.label(),
            meta = meta,
            query = query,
            scanThumb = scanThumbName?.let { wishlist.thumbFile(it) }?.takeIf { it.isFile }
                ?: items.firstNotNullOfOrNull { thumbFile(it) },
            resultCount = items.size,
            bookmarkedCount = bookmarked,
        )
    }

    private fun SessionKind.label(): String = when (this) {
        SessionKind.OFFLINE_MATCH -> "Offline comparison"
        SessionKind.ONLINE_SEARCH -> "Online search"
        SessionKind.RESULT_PROFILE -> "Offline + online"
    }

    private fun thumbFile(item: SavedItem): File? = if (!DistributionPolicy.showSavedItem(item.kind.name, item.provider)) null else item.thumbName?.let { wishlist.thumbFile(it) }?.takeIf { it.isFile }

    private fun SavedItem.toUi(library: Library): SavedItemUi {
        val visible = DistributionPolicy.showSavedItem(kind.name, provider)
        return SavedItemUi(
            id = id,
            title = if (visible) title else "Catalogue result unavailable in this edition",
            url = url.takeIf { visible },
            domain = sourceDomain.takeIf { visible },
            provider = provider.takeIf { visible },
            meta = if (!visible) "Saved data is preserved." else listOfNotNull(
                circle?.let { "circle $it" },
                authors.joinToString(", ").ifEmpty { null },
                identifier?.let { "id $it" },
                cell?.let { "cell $it" },
                percent?.let { Formatting.percent(it) + "%" },
                price,
                availability,
            ).joinToString(" \u00B7 "),
            circle = circle.takeIf { visible },
            description = description.takeIf { visible },
            // The card's own lines, built from the stored fields rather than from `meta`, so a saved
            // bookmark reads exactly like the same online result did on the Search tab.
            authors = if (visible) authors else emptyList(),
            identifier = identifier.takeIf { visible },
            price = price.takeIf { visible },
            availability = availability.takeIf { visible },
            matchType = BookmarkPresentation.matchTypeLabel(matchType, matchTypeVerified),
            kind = kind,
            kindLabel = when (kind) {
                ItemKind.WORKBOOK_MATCH -> "Workbook match"
                ItemKind.ONLINE_RESULT -> "Online result"
                ItemKind.MANUAL_BOOKMARK -> "Custom bookmark"
            },
            bookmarked = library.isBookmarked(id),
            thumb = thumbFile(this),
            addedText = Formatting.timestamp(createdAtMillis),
            cell = cell,
            percentText = percent?.let { Formatting.percent(it) + "%" },
        )
    }

    /** One workbook match as the store sees it: cell, cosine and percent are real, the rest is not invented. */
    private fun RankedMatch.toDraft() = ItemDraft(
        kind = ItemKind.WORKBOOK_MATCH,
        title = image.cell,
        description = image.source.label,
        matchType = MatchType.WORKBOOK,
        matchTypeVerified = true,
        cell = image.cell,
        cosine = cosine,
        percent = percent,
        thumbJpeg = image.thumbJpeg,
    )


    // =====================================================================================
    // Toast + prompt (always touched on the main thread)
    // =====================================================================================

    fun showToast(text: String, kind: ToastKind) {
        viewModelScope.launch {
            val id = ++toastSeq
            _ui.update { it.copy(toast = ToastUi(id, text, kind)) }
            toastJob?.cancel()
            toastJob = launch {
                delay(TOAST_MS)
                _ui.update { s -> if (s.toast?.id == id) s.copy(toast = null) else s }
            }
        }
    }

    private fun showPrompt(recordId: String?, text: String) {
        val id = ++promptSeq
        _ui.update { it.copy(prompt = PromptUi(id, recordId, text)) }
        hidePromptSoon(Config.WISHLIST_PROMPT_MS, id)
    }

    private fun hidePromptSoon(afterMs: Long, onlyId: Long? = null) {
        promptJob?.cancel()
        promptJob = viewModelScope.launch {
            if (afterMs > 0) delay(afterMs)
            _ui.update { s -> if (onlyId == null || s.prompt?.id == onlyId) s.copy(prompt = null) else s }
        }
    }

    override fun onCleared() {
        camera.shutdown()
        online.shutdown()
        comments.close()
        connectivity.close()
        embedder?.close()
        embedder = null
        wishlistExecutor.shutdown()
        super.onCleared()
    }

    private companion object {
        const val TOAST_MS = 4500L
    }
}

/**
 * Maps the Author repository's decoded pictures onto the UI's immutable state (v2.6.0 amendment).
 *
 * `asImageBitmap()` wraps the existing `Bitmap` rather than copying it, so this stays cheap even though the state
 * is republished whenever the background refresh makes progress.
 */
private fun AuthorState<DecodedImage>.toUi(): AuthorUi = AuthorUi(
    markdown = markdown,
    source = source,
    images = images.mapValues { (_, image) ->
        AuthorImageUi(image.bitmap.asImageBitmap(), image.aspectRatio, image.animation)
    },
    refreshing = refreshing,
    refreshedAt = refreshedAt,
    lastFailure = lastFailure,
)


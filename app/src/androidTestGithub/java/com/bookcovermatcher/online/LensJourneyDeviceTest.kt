// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.AppTab
import com.bookcovermatcher.LaunchWorkbookIntegrationTest
import com.bookcovermatcher.SearchResultsTab
import com.bookcovermatcher.core.online.ProductSearchOutcome
import com.bookcovermatcher.core.online.ProductSearchResult
import com.bookcovermatcher.core.remote.RemoteDiagnostics
import com.bookcovermatcher.data.ImportResult
import com.bookcovermatcher.data.OnlineSearchPrefs
import com.bookcovermatcher.data.RemoteOrigin
import com.bookcovermatcher.data.WorkbookLibrary
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import com.bookcovermatcher.data.launchKey
import com.bookcovermatcher.ui.LensResultControls
import com.bookcovermatcher.ui.LensSearchHost
import com.bookcovermatcher.ui.theme.BookCoverTheme
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt in with -e lensJourney true on an emulator. Only the two network boundaries are replaced. */
class LensJourneyDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val fixture = LaunchWorkbookIntegrationTest()
    private val id = "BJ00000001"
    private val url = "https://www.dlsite.com/books/work/=/product_id/$id.html"
    private val marketPage = "https://paypayfleamarket.yahoo.co.jp/item/z123"

    private fun tree(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        repeat(node.childCount) { node.getChild(it)?.let { child -> yieldAll(tree(child)) } }
    }

    private suspend fun button(label: String): AccessibilityNodeInfo = withContext(Dispatchers.Default) {
        repeat(80) {
            val root = inst.uiAutomation.rootInActiveWindow?.takeIf { it.packageName == inst.targetContext.packageName }
            val text = root?.let { tree(it).firstOrNull { n -> n.text?.toString() == label && n.isVisibleToUser } }
            val button = generateSequence(text) { it.parent }.firstOrNull { it.isEnabled && it.isClickable }
            if (button != null) return@withContext button
            delay(80)
        }
        error("No native match for $label")
    }

    private fun sampleCover(file: File) {
        val bitmap = Bitmap.createBitmap(128, 192, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(android.graphics.Color.rgb(50, 97, 130))
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun listing(query: String): ProductSearchOutcome = ProductSearchOutcome.Found(query, listOf(
        ProductSearchResult(id, "夜の港", listOf("Rin"), circle = "Harbor Press", publishedYear = null,
            publishers = listOf("Sample Books"), pageCount = null, languages = emptyList(), coverUrl = null,
            detailUrl = url, source = "DLsite", providerId = "dl", priceText = "600"),
    ), 1)

    @Test fun selectedProviderEnrichesOnlyTheTappedMatch() = journey(selected = true)
    @Test fun deselectedProviderKeepsOnlyLinkAndIdWithoutLookup() = journey(selected = false)
    @Test fun launchChoiceSurvivesPinnedOneDriveTwinAndLensReviewLeavesBothIntact() =
        journey(selected = true, reopen = true)
    @Test fun selectedShopCardFillsOnlyCaptionAndLinkThroughDriveReview() =
        journey(selected = true, reopen = true, page = marketPage,
            caption = "中国嫁日記 同人誌 総集編｜Yahoo!フリマ（旧PayPayフリマ）")
    @Test fun verifiedProductTitleTakesPriorityOverCardCaption() =
        journey(selected = true, caption = "Different cover title")

    private val zine = "https://minne.com/items/39918102"
    private val baseItem = "https://fixture.thebase.in/items/42"
    @Test fun captionlessBaseListingOpensReviewOnlyForTheSelectedSeller() =
        journey(selected = true, reopen = true, page = baseItem, caption = "Image")
    @Test fun missingCardTitleChecksOnlySelectedListingAndOpensDriveReview() =
        journey(selected = true, reopen = true, page = zine, caption = "Image")
    @Test fun missingShopMetadataKeepsOriginalLinkAndEditableDraft() =
        journey(selected = false, page = zine, caption = "Image")

    private fun journey(selected: Boolean, reopen: Boolean = false, page: String = url, caption: String? = null) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("lensJourney") == "true")
        assumeTrue(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish" || Build.MODEL.startsWith("sdk_gphone"))
        val base = inst.targetContext
        // This debug-only, non-exported host has no BCM launcher or Author-page refresh.
        val intent = Intent(base, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        assertFalse(base.packageManager.getActivityInfo(requireNotNull(intent.component), 0).exported)
        val root = Files.createTempDirectory(base.cacheDir.toPath(), "lens-journey-").toFile()
        val app = LaunchWorkbookIntegrationTest.TestApplication(base, root)
        val oldSink = RemoteDiagnostics.sink
        try {
            OnlineSearchPrefs(app).apply {
                enabled = true
                setProviderSelected("dl", selected)
            }
            val directory = File(app.filesDir, "workbooks")
            val library = WorkbookLibrary(directory)
            val bytes = fixture.workbook(1)
            val entry = (library.importLinked(bytes.inputStream(), "Sample.xlsm", 2L, WorkbookOrigin.GOOGLE_DRIVE,
                RemoteOrigin("fixture-only", accountKey = SelectedDriveFile.GRANT_KEY)) as ImportResult.Added).workbook
            // Match the filename and contents exactly. Neither is enough to identify a destination.
            val twin = if (reopen) {
                val other = (library.importLinked(bytes.inputStream(), "Sample.xlsm", 3L, WorkbookOrigin.ONEDRIVE,
                    RemoteOrigin("fixture-twin", accountKey = "test-account")) as ImportResult.Added).workbook
                requireNotNull(library.setPinned(other.id, true))
            } else null
            val index = File(directory, "library.json")
            val before = index.readBytes()
            val files = requireNotNull(directory.list()).toSet()
            val png = File(app.cacheDir, "picked.png").also(::sampleCover)
            val queries = ConcurrentLinkedQueue<Triple<String, String, Int>>()
            val other = url.replace(id, "BJ00000002")
            val links = listOf(
                "https://www.google.com/imgres?imgurl=${Uri.encode(other)}&imgrefurl=${Uri.encode("$url?ref=fixture")}",
                other,
            )
            val matches = if (caption == null) LensPage.products(links.asSequence())
                else listOf(LensPage.Match(page, caption))

            ActivityScenario.launch<ComponentActivity>(intent).use { screen ->
                lateinit var host: ComponentActivity
                screen.onActivity { host = it }
                runBlocking {
                    if (twin != null) fixture.withViewModel(app) {
                        chooseSavedCopy(entry)
                        val visible = requireNotNull(ui.first { !it.workbookLoading && it.workbook != null }.workbook)
                        setLaunchWorkbook(visible, true)
                        assertEquals(entry.launchKey(), ui.value.launchWorkbookKey)
                    }
                    fixture.withViewModel(app) {
                        val vm = this
                        if (reopen) openLaunchWorkbook() else chooseSavedCopy(entry)
                        val book = requireNotNull(ui.first { !it.workbookLoading && it.workbook != null }.workbook)
                        assertEquals(entry.launchKey(), book.savedKey)
                        onImagePicked(Uri.fromFile(png))
                        val crop = requireNotNull(cropReview.first { it != null })
                        finishCrop(crop.image)
                        val state = ui.first { it.target != null && !it.coverLoading }
                        assertEquals(png.name, state.imageName)
                        online.ui.first { it.enabled && it.reverse.providers.isNotEmpty() && it.providers.any { p -> p.id == "dl" } }
                        // ReverseDiscovery publishes its rows from its constructor. Main.immediate
                        // can resume the collector above before the controller assigns the instance.
                        // Wait for the live activation under the fixture's overall timeout.
                        while (online.discovery?.reverseAvailable?.invoke() != true) delay(16)
                        val discovery = requireNotNull(online.discovery)
                        assertEquals(selected, online.selectedRecordSource("dl") != null)
                        discovery.shareCover(host, google = true)
                        val search = requireNotNull(discovery.lens.value)
                        assertTrue(discovery.current(search))
                        // The rendered page is local. Skip external handoff recovery and its device key.
                        search.submitted = true
                        host.setContent {
                            BookCoverTheme {
                                LensSearchHost(vm,
                                    lookup = { source, query, limit ->
                                        queries.add(Triple(source.name, query, limit))
                                        listing(query)
                                    },
                                    productTitle = { link ->
                                        queries.add(Triple("listing", link, 1))
                                        if (selected && link == baseItem) "夏の記録"
                                        else if (selected) "ゆるっと一人旅8 台湾 2024.4" else ""
                                    },
                                    browser = { _, pick, _, close ->
                                        LensResultControls(matches, checked = true, error = false,
                                            pick = { if (caption == null) pick(it) else pick(it, caption) },
                                            seeAll = {}, external = {}, close = close)
                                    },
                                )
                            }
                        }
                        val match = button(caption ?: "DLsite · $id")
                        assertFalse(search.imported)
                        assertTrue(queries.isEmpty())
                        assertTrue(online.ui.value.reverse.candidates.isEmpty())
                        assertNull(records.ui.value)
                        assertTrue(withContext(Dispatchers.Default) {
                            match.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        })

                        val form = requireNotNull(records.ui.first { it != null && !it.busy })
                        assertNull(form.error)
                        assertTrue(search.imported)
                        assertNull(discovery.lens.value)
                        assertSame(book, ui.value.workbook)
                        assertSame(state.target, ui.value.target)
                        assertEquals(AppTab.SEARCH, ui.value.tab)
                        assertEquals(SearchResultsTab.ONLINE, ui.value.searchTab)
                        assertEquals(page, online.ui.value.reverse.candidates.single().sourceUrl)
                        val expected = mapOf(4 to url, 7 to id)
                        if (page == zine || page == baseItem) {
                            assertEquals(listOf(Triple("listing", page, 1)), queries.toList())
                            val title = if (page == baseItem) "夏の記録" else "ゆるっと一人旅8 台湾 2024.4"
                            val values = if (selected) mapOf(0 to title, 4 to page) else mapOf(4 to page)
                            assertEquals(values, form.values)
                            assertEquals(values[0].orEmpty(), online.ui.value.reverse.candidates.single().title)
                        } else if (page == marketPage) {
                            assertTrue(queries.isEmpty())
                            assertEquals(mapOf(0 to "中国嫁日記 同人誌 総集編", 4 to marketPage), form.values)
                        } else if (selected) {
                            assertEquals(listOf(Triple("DLsite", id, 1)), queries.toList())
                            assertEquals(expected + mapOf(0 to "夜の港", 1 to "Rin", 2 to "Harbor Press",
                                8 to "600", 9 to "Sample Books"), form.values)
                        } else {
                            assertTrue(queries.isEmpty())
                            assertEquals(expected, form.values)
                        }
                        val jpeg = requireNotNull(form.cover)
                        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, size)
                        assertEquals(128, size.outWidth)
                        assertEquals(192, size.outHeight)
                        assertEquals(entry.id, form.linked?.id)
                        assertEquals(129, requireNotNull(form.sheet).row + 1)
                        assertFalse(form.cloudReview)
                        assertFalse(form.afterSave.continues)
                        assertFalse(form.edited)
                        if (reopen) {
                            // Check a hand-filled field alongside the real imported suggestions.
                            records.change(5, "Review only")
                            records.reviewCloud()
                            val review = requireNotNull(records.ui.first { it != null && !it.busy })
                            assertNull(review.error)
                            assertTrue(review.cloudReview)
                            assertEquals("Google Drive", review.provider)
                            assertEquals(entry.launchKey(), review.linked?.launchKey())
                            assertEquals(entry.launchKey(), ui.value.launchWorkbookKey)
                            assertEquals(form.values + (5 to "Review only"), review.values)
                            assertArrayEquals(jpeg, review.cover)
                            assertNull(review.editRow)
                            assertFalse(review.expansionAccepted)
                            val sheet = requireNotNull(review.sheet)
                            assertEquals("Books", sheet.sheet.name)
                            assertEquals(129, sheet.row + 1)
                            assertEquals("Existing volume 128", sheet.records.last().values.first())
                        }
                        // No record editor submit callback, picker or authorization launcher is mounted.
                        host.setContent {}
                    }
                }
            }
            assertEquals(files, requireNotNull(directory.list()).toSet())
            assertArrayEquals(before, index.readBytes())
            assertArrayEquals(bytes, library.fileOf(entry).readBytes())
            if (twin != null) assertArrayEquals(bytes, library.fileOf(twin).readBytes())
        } finally {
            RemoteDiagnostics.sink = oldSink
            try { app.dispose() } finally { root.deleteRecursively() }
        }
    }
}

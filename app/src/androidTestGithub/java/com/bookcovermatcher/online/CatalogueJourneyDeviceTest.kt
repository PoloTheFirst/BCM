// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.CommentsSection
import com.bookcovermatcher.LaunchWorkbookIntegrationTest
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.WorkbookRecordUi
import com.bookcovermatcher.core.autoscan.Boundary
import com.bookcovermatcher.core.autoscan.Corner
import com.bookcovermatcher.core.excel.JavaZipSource
import com.bookcovermatcher.core.excel.WorkbookRecordWriter
import com.bookcovermatcher.core.online.ProductSearchOutcome
import com.bookcovermatcher.core.online.ProductSearchResult
import com.bookcovermatcher.core.remote.RemoteDiagnostics
import com.bookcovermatcher.data.LocalWorkbookSource
import com.bookcovermatcher.data.OnlineSearchPrefs
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.WorkbookFiles
import com.bookcovermatcher.data.WorkbookLibrary
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.launchKey
import com.bookcovermatcher.ui.LensResultControls
import com.bookcovermatcher.ui.LensSearchHost
import com.bookcovermatcher.ui.OpenWorkbookDocument
import com.bookcovermatcher.ui.theme.BookCoverTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt in with -e catalogueJourney true on a disposable emulator. Only Lens and the shop are fixtures. */
class CatalogueJourneyDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext
    private val resolver = context.contentResolver
    private val fixture = LaunchWorkbookIntegrationTest()
    private val product = "BJ00000001"
    private val url = "https://www.dlsite.com/books/work/=/product_id/$product.html"
    private val suggestions = mapOf(0 to "夜の港", 1 to "Rin", 2 to "Harbor Press", 4 to url,
        7 to product, 8 to "600", 9 to "Sample Books")
    private val macro = byteArrayOf(0, -1, 12, 63, 0, 7, -128, 42)

    /** The placeholder is opaque binary data, never executable VBA. Keep the real OOXML relationships. */
    private fun workbook(): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            fun part(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            ZipInputStream(fixture.workbook(1).inputStream()).use { input ->
                while (true) {
                    val name = input.nextEntry?.name ?: break
                    val bytes = input.readBytes()
                    part(name, when (name) {
                        "[Content_Types].xml" -> bytes.decodeToString().replace("</Types>",
                            """<Override PartName="/xl/vbaProject.bin" ContentType="application/vnd.ms-office.vbaProject"/></Types>""").toByteArray()
                        "xl/_rels/workbook.xml.rels" -> bytes.decodeToString().replace("</Relationships>",
                            """<Relationship Id="rIdVba" Type="http://schemas.microsoft.com/office/2006/relationships/vbaProject" Target="vbaProject.bin"/></Relationships>""").toByteArray()
                        else -> bytes
                    })
                }
            }
            part("xl/vbaProject.bin", macro)
        }
        return output.toByteArray()
    }

    private fun galleryPhoto(file: File) {
        val bitmap = Bitmap.createBitmap(256, 384, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.WHITE)
            Canvas(bitmap).drawRect(64f, 96f, 192f, 288f, Paint().apply { color = Color.rgb(50, 97, 130) })
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun assertCropped(jpeg: ByteArray) {
        val options = BitmapFactory.Options()
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options))
        try {
            assertEquals("image/jpeg", options.outMimeType)
            assertEquals(128, bitmap.width)
            assertEquals(192, bitmap.height)
            // Resizing the white frame to the expected dimensions is not a crop.
            for (x in listOf(4, 123)) for (y in listOf(4, 187)) {
                val pixel = bitmap.getPixel(x, y)
                assertTrue(Color.red(pixel) in 40..60 && Color.blue(pixel) in 120..140)
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun tree(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        repeat(node.childCount) { node.getChild(it)?.let { child -> yieldAll(tree(child)) } }
    }

    /** Never select the first item in Files, or tap an unrelated app while the screen is changing. */
    private suspend fun tap(label: String, files: Boolean = false) = withContext(Dispatchers.Default) {
        repeat(if (files) 150 else 60) {
            val root = inst.uiAutomation.rootInActiveWindow
            val pkg = root?.packageName?.toString()
            val allowed = if (files) pkg?.endsWith(".documentsui") == true else pkg == context.packageName
            if (root != null && allowed) {
                val match = tree(root).firstOrNull { node ->
                    node.isVisibleToUser && (node.text?.toString() == label || node.contentDescription?.toString() == label)
                }
                val button = generateSequence(match) { it.parent }.firstOrNull { it.isEnabled && it.isClickable }
                if (button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return@withContext
            }
            delay(100)
        }
        error("Could not select the exact fixture in " + if (files) "Android Files" else "Lens matches")
    }

    private suspend fun pick(screen: ActivityScenario<ComponentActivity>, name: String): Uri {
        val result = CompletableDeferred<Uri?>()
        val downloads = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents",
            "primary:${Environment.DIRECTORY_DOWNLOADS}")
        screen.onActivity { host ->
            host.activityResultRegistry.register(name, ActivityResultContracts.StartActivityForResult()) {
                result.complete(it.data?.data)
            }.launch(OpenWorkbookDocument.createIntent(host, arrayOf("*/*"))
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                .putExtra(DocumentsContract.EXTRA_INITIAL_URI, downloads))
        }
        tap(name, files = true)
        return requireNotNull(withTimeout(6000) { result.await() })
    }

    private fun read(uri: Uri) = requireNotNull(resolver.openInputStream(uri)).use { it.readBytes() }

    private suspend fun MainViewModel.form(): WorkbookRecordUi {
        val draft = requireNotNull(records.ui.first { it != null && !it.busy })
        assertNull(draft.error)
        assertNull(draft.recoveryNotice)
        return draft
    }

    private suspend fun MainViewModel.importCard(host: ComponentActivity, png: File): WorkbookRecordUi {
        onImagePicked(Uri.fromFile(png))
        val pending = requireNotNull(cropReview.first { it != null })
        val crop = Boundary(listOf(Corner(.25f, .25f), Corner(.75f, .25f), Corner(.75f, .75f), Corner(.25f, .75f)))
        finishCrop(pending.straighten(crop))
        assertEquals(png.name, ui.first { it.target != null && !it.coverLoading }.imageName)
        online.ui.first { it.enabled && it.reverse.providers.isNotEmpty() && it.providers.any { p -> p.id == "dl" } }
        while (online.discovery?.reverseAvailable?.invoke() != true) delay(16)
        assertNotNull(online.selectedRecordSource("dl"))
        val discovery = requireNotNull(online.discovery)
        discovery.shareCover(host, google = true)
        val session = requireNotNull(discovery.lens.value)
        assertTrue(session.google && discovery.current(session))
        assertCropped(session.jpeg)
        // Render the native results, bypassing only network submission and live product lookup.
        session.submitted = true
        val other = url.replace(product, "BJ00000002")
        val links = listOf("https://www.google.com/imgres?imgurl=${Uri.encode(other)}&imgrefurl=${Uri.encode(url)}", other)
        val queries = ConcurrentLinkedQueue<Triple<String, String, Int>>()
        val vm = this
        host.setContent {
            BookCoverTheme {
                LensSearchHost(vm,
                    lookup = { source, query, limit ->
                        queries.add(Triple(source.name, query, limit))
                        ProductSearchOutcome.Found(query, listOf(ProductSearchResult(
                            product, "夜の港", listOf("Rin"), circle = "Harbor Press", publishedYear = null,
                            publishers = listOf("Sample Books"), pageCount = null, languages = emptyList(),
                            coverUrl = null, detailUrl = url, source = "DLsite", providerId = "dl", priceText = "600",
                        )), 1)
                    },
                    browser = { _, pick, _, close ->
                        LensResultControls(LensPage.products(links.asSequence()), checked = true,
                            error = false, pick = pick, seeAll = {}, external = {}, close = close)
                    },
                )
            }
        }
        assertNull(records.ui.value)
        tap("DLsite · $product")
        val draft = form()
        assertTrue(session.imported)
        assertEquals(listOf(Triple("DLsite", product, 1)), queries.toList())
        assertEquals(url, online.ui.value.reverse.candidates.single().sourceUrl)
        assertEquals(suggestions, draft.values)
        assertFalse(draft.edited)
        assertNull(draft.editRow)
        assertCropped(requireNotNull(draft.cover))
        host.setContent {}
        return draft
    }

    private suspend fun MainViewModel.addThenEdit(
        host: ComponentActivity, png: File, store: WorkbookLibrary, uri: Uri, media: Uri, original: ByteArray,
    ) {
        importWorkbook(uri, validateDocument = true, activate = true)
        val opened = ui.first { !it.libraryBusy && !it.workbookLoading && it.workbook != null && it.savedWorkbooks.size == 1 }
        val source = opened.savedWorkbooks.single()
        assertEquals(source.launchKey(), opened.workbook?.savedKey)
        assertEquals(WorkbookOrigin.LOCAL, source.origin)
        assertEquals("xlsm", source.format)
        assertEquals(uri.toString(), source.local?.uri)
        assertTrue(resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission && it.isWritePermission })
        val draft = importCard(host, png)
        val initial = requireNotNull(draft.sheet)
        assertEquals("Books", initial.sheet.name)
        assertEquals(127, initial.records.size)
        assertEquals(129, initial.row + 1)
        assertEquals(6, initial.coverColumn)
        val notes = initial.fields.single { it.label == "Notes" }.column
        assertEquals(5, notes)
        assertFalse(draft.values.containsKey(notes))
        val jpeg = requireNotNull(draft.cover).copyOf()

        suspend fun submit(previous: SavedWorkbook, before: ByteArray, editRow: Int?, note: String): ByteArray {
            val expected = suggestions + (notes to note)
            records.change(notes, note)
            records.reviewCloud()
            val review = form()
            assertTrue(review.cloudReview && review.expansionReady)
            assertEquals(previous.id, review.linked?.id)
            assertEquals(previous.local, review.linked?.local)
            assertEquals(previous.sha256, review.source.sha256)
            assertEquals(editRow, review.editRow)
            assertEquals(129, (editRow ?: requireNotNull(review.sheet).row) + 1)
            assertEquals(expected, review.values.filterValues { it.isNotBlank() })
            // Filling fields and preflight must leave the picked file and the imported copy untouched.
            withContext(Dispatchers.IO) {
                assertArrayEquals(before, read(media))
                assertArrayEquals(before, read(uri))
                assertArrayEquals(before, store.fileOf(previous).readBytes())
            }
            records.requestUpdate(null) { error("A local document must not request cloud authorization") }
            val done = records.ui.first { it == null || !it.busy }
            assertNull(done?.error ?: done?.recoveryNotice, done)
            // The controller clears the form before its callback installs the verified new revision.
            val preview = comments.ui.first { it.open && !it.loading && it.sha256 != previous.sha256 }
            assertNull(preview.error)
            assertEquals(CommentsSection.CATALOGUE, preview.section)
            assertEquals("Books", preview.selectedSheet)
            assertEquals(suggestions[0], preview.catalogueQuery)
            val cover = requireNotNull(preview.model).comments.single()
            assertEquals("Books", cover.sheetName)
            assertEquals("G129", cover.cell)
            val reloaded = ui.first { !it.libraryBusy && !it.workbookLoading &&
                it.savedWorkbooks.singleOrNull()?.sha256 == preview.sha256 }
            assertEquals(source.id, reloaded.openWorkbookId)
            assertEquals(source.launchKey(), reloaded.workbook?.savedKey)
            val current = reloaded.savedWorkbooks.single()
            assertEquals(source.id, current.id)
            assertEquals(source.local, current.local)
            return withContext(Dispatchers.IO) {
                val bytes = read(media)
                assertFalse(before.contentEquals(bytes))
                assertArrayEquals(bytes, read(uri))
                val file = store.fileOf(current)
                assertArrayEquals(bytes, file.readBytes())
                assertTrue(store.hasVerifiedCopy(current))
                val sheet = WorkbookRecordWriter.inspect(file).single()
                assertEquals(initial.fields, sheet.fields)
                assertEquals(initial.records, sheet.records.dropLast(1))
                assertEquals(129, sheet.records.last().row + 1)
                assertEquals(expected, sheet.existingValues(initial.row).filterValues { it.isNotBlank() })
                JavaZipSource(ZipFile(file)).use { zip ->
                    assertArrayEquals(jpeg, zip.read(cover.mediaPaths.single()))
                    assertArrayEquals(macro, zip.read("xl/vbaProject.bin"))
                    val types = requireNotNull(zip.readText("[Content_Types].xml"))
                    assertTrue(types.contains("macroEnabled.main+xml"))
                    assertTrue(types.contains("application/vnd.ms-office.vbaProject"))
                    assertTrue(requireNotNull(zip.readText("xl/_rels/workbook.xml.rels")).contains("vbaProject.bin"))
                }
                bytes
            }
        }

        val added = submit(source, original, null, "Convention & shelf 4")
        val updated = ui.value.savedWorkbooks.single()
        // Reopen from the freshly loaded catalogue, the same action as Edit on the result card.
        openRecordEditor(editRow = initial.row, editSheet = initial.sheet.name)
        val edit = form()
        assertEquals(initial.row, edit.editRow)
        assertEquals("Convention & shelf 4", edit.values[notes])
        assertFalse(edit.cloudReview)
        submit(updated, added, initial.row, "Convention & shelf 7")
    }

    @Test fun pickedImageToReviewedXlsmAppendAndEdit() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("catalogueJourney") == "true")
        assumeTrue("Use a disconnected test device", android.provider.Settings.Global.getInt(
            resolver, android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) == 1)
        assumeTrue("Use a disposable emulator with Android Files",
            Build.VERSION.SDK_INT >= 29 && Build.HARDWARE in setOf("ranchu", "goldfish"))
        val intent = Intent(context, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        assertFalse(context.packageManager.getActivityInfo(requireNotNull(intent.component), 0).exported)
        val original = workbook()
        val name = "bcm-${UUID.randomUUID().toString().take(12)}.xlsm"
        val media = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.ms-excel.sheet.macroEnabled.12")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        try {
            requireNotNull(resolver.openOutputStream(media, "wt")).use { it.write(original) }
            assertEquals(1, resolver.update(media, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null))
            ActivityScenario.launch<ComponentActivity>(intent).use { screen ->
                runBlocking {
                    val uri = pick(screen, name)
                    assertTrue(DocumentsContract.isDocumentUri(context, uri))
                    assertTrue(uri.authority in setOf("com.android.externalstorage.documents", "com.android.providers.downloads.documents"))
                    assertEquals(name, WorkbookFiles.displayName(context, uri))
                    assertArrayEquals(original, read(uri))
                    assertFalse(resolver.persistedUriPermissions.any { it.uri == uri })
                    lateinit var host: ComponentActivity
                    screen.onActivity { host = it }
                    val root = Files.createTempDirectory(context.cacheDir.toPath(), "catalogue-journey-").toFile()
                    val app = LaunchWorkbookIntegrationTest.TestApplication(context, root)
                    val oldSink = RemoteDiagnostics.sink
                    try {
                        OnlineSearchPrefs(app).apply {
                            enabled = true
                            setProviderSelected("dl", true)
                        }
                        val store = WorkbookLibrary(File(app.filesDir, "workbooks"))
                        val photo = File(app.cacheDir, "gallery.png").also(::galleryPhoto)
                        fixture.withViewModel(app) { addThenEdit(host, photo, store, uri, media, original) }
                    } finally {
                        RemoteDiagnostics.sink = oldSink
                        LocalWorkbookSource(context).releaseIfUnused(uri.toString(), emptyList())
                        try { app.dispose() } finally { root.deleteRecursively() }
                    }
                    assertFalse(resolver.persistedUriPermissions.any { it.uri == uri })
                }
            }
        } finally {
            // Only the MediaStore item this test inserted can ever be deleted.
            assertEquals(1, resolver.delete(media, null, null))
        }
    }
}

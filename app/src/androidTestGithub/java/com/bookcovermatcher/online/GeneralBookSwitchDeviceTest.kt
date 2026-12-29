// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.content.Context
import android.content.ContextWrapper
import android.util.LruCache
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.CatalogueUi
import com.bookcovermatcher.ProviderState
import com.bookcovermatcher.core.online.ProductSearchDataSource
import com.bookcovermatcher.core.online.ProductSearchOutcome
import com.bookcovermatcher.core.online.ProductSearchResult
import com.bookcovermatcher.core.online.ProviderCatalog
import com.bookcovermatcher.data.OnlineSearchPrefs
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

/** No network. Fixture catalogues and a private in-memory cover cache pause one reply at a time. */
class GeneralBookSwitchDeviceTest {
    private val base = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefix = "book-switch-" + UUID.randomUUID()
    private val context = object : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(prefix + name, mode)
    }
    private val started = CountDownLatch(1)
    private val release = CountDownLatch(1)
    private val bookQueries = AtomicInteger()
    private val bookCovers = AtomicInteger()
    private val owner = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private suspend fun drain() = withTimeout(8000) {
        owner.coroutineContext.job.children.toList().joinAll()
    }

    private fun pause() {
        started.countDown()
        check(release.await(20, TimeUnit.SECONDS))
    }

    private fun fixture(
        pauseQuery: Boolean, booksOnly: Boolean = false,
        test: suspend (OnlineSearchController) -> Unit,
    ) = runBlocking {
        val ids = if (booksOnly) listOf("ol") else listOf("dl", "ol", "gb")
        val prefs = OnlineSearchPrefs(context).apply {
            enabled = true
            selectedProviders = ids.toSet()
            secondarySources = true
        }
        val sources = ids.map { id ->
            object : ProductSearchDataSource {
                override val name = requireNotNull(ProviderCatalog.byId(id)).name
                override fun search(query: String, limit: Int): ProductSearchOutcome {
                    if (id != "dl") bookQueries.incrementAndGet()
                    if (id == "ol" && pauseQuery) pause()
                    val item = ProductSearchResult(id, query, emptyList(), publishedYear = null,
                        publishers = emptyList(), pageCount = null, languages = emptyList(),
                        coverUrl = "fixture:$id", detailUrl = "https://example.invalid/$id",
                        source = name, providerId = id)
                    return ProductSearchOutcome.Found(query, listOf(item), 1)
                }
            }
        }
        val cache = object : LruCache<String, ByteArray>(8) {
            override fun create(key: String): ByteArray {
                if (key == "fixture:dl") return byteArrayOf(1)
                if (bookCovers.incrementAndGet() == 1 && !pauseQuery) pause()
                return byteArrayOf(2)
            }
        }
        try {
            val controller = withContext(Dispatchers.Main) {
                val groups = com.bookcovermatcher.plugins.editionGroups.mapNotNull { group ->
                    val members = sources.filter { source -> group.entries.any { it.name == source.name } }
                    if (members.isEmpty()) null else com.bookcovermatcher.plugins.ActivePlatforms(group, members)
                }
                OnlineSearchController(context, owner, prefs, covers = CoverImageLoader(cache = cache), activeGroups = { groups })
            }
            withContext(Dispatchers.Main) {
                controller.onCapture(byteArrayOf(1, 2, 3))
                controller.search("Moonlight")
            }
            assertTrue("Fixture did not receive the request", started.await(8, TimeUnit.SECONDS))
            test(controller)
        } finally {
            release.countDown()
            owner.cancel()
            base.deleteSharedPreferences(prefix + "bookcover_online")
        }
    }

    private suspend fun loaded(controller: OnlineSearchController): CatalogueUi.Found = withTimeout(8000) {
        controller.ui.first { ui ->
            val found = ui.catalogue as? CatalogueUi.Found
            found != null && found.items.all { it.coverJpeg != null }
        }.catalogue as CatalogueUi.Found
    }

    @Test fun disablingBooksStopsBookOnlySearch() = fixture(pauseQuery = true, booksOnly = true) { controller ->
        withContext(Dispatchers.Main) { controller.setSecondarySources(false) }
        release.countDown()
        drain()
        assertEquals(CatalogueUi.Idle, controller.ui.value.catalogue)
        assertFalse(controller.ui.value.isBusy)
        assertEquals("Moonlight", controller.ui.value.query)
        assertEquals(0, bookCovers.get())
    }

    @Test fun togglingDuringSearchRejectsOldBookRepliesAndAllowsFreshSearch() = fixture(true) { controller ->
        withContext(Dispatchers.Main) {
            controller.setSecondarySources(false)
            controller.setSecondarySources(true)
        }
        release.countDown()
        val result = loaded(controller)
        assertEquals("DLsite", result.items.single().source)
        assertArrayEquals(byteArrayOf(1), result.items.single().coverJpeg)
        assertEquals(0, bookCovers.get())
        withContext(Dispatchers.Main) { controller.search("Moonlight") }
        assertEquals(3, loaded(controller).items.size)
        assertEquals(2, bookCovers.get())
    }

    @Test fun disablingBooksDuringCoverFetchPreservesShopAndSkipsRemainingBooks() = fixture(false) { controller ->
        assertEquals(3, (controller.ui.value.catalogue as CatalogueUi.Found).items.size)
        withContext(Dispatchers.Main) { controller.setSecondarySources(false) }
        val current = controller.ui.value
        assertEquals("DLsite", (current.catalogue as CatalogueUi.Found).items.single().source)
        assertEquals(ProviderState.RESULTS, current.providers.single { it.id == "dl" }.state)
        assertEquals(ProviderState.SKIPPED, current.providers.single { it.id == "ol" }.state)
        release.countDown()
        drain()
        assertArrayEquals(byteArrayOf(1), loaded(controller).items.single().coverJpeg)
        withContext(Dispatchers.Main) { controller.search("Moonlight") }
        assertEquals("DLsite", loaded(controller).items.single().source)
        assertEquals(2, bookQueries.get())
        assertEquals(1, bookCovers.get())
    }
}

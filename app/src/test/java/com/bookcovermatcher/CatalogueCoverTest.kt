// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher

import com.bookcovermatcher.core.online.OnlineAggregator
import com.bookcovermatcher.core.online.ProductSearchResult
import org.junit.Assert.*
import org.junit.Test

class CatalogueCoverTest {
    private fun result(provider: String) = ProductSearchResult(
        id = "123", title = "Shared title", authors = emptyList(), publishedYear = null,
        publishers = emptyList(), pageCount = null, languages = emptyList(),
        coverUrl = "fixture:$provider", detailUrl = "https://example.invalid/$provider/123",
        source = provider, providerId = provider,
    )

    private fun published(vararg results: ProductSearchResult): CatalogueUi.Found {
        val merged = OnlineAggregator.merge(results.map { listOf(it) })
        return CatalogueUi.Found("Shared title", merged.map { item ->
            ProductResultUi(
                id = item.id, key = OnlineAggregator.itemKey(item), title = item.title,
                authors = "", meta = "", languages = "", coverJpeg = null, detailUrl = item.detailUrl,
                source = item.source, provider = item.source, sourceDomain = null, identifier = item.id,
            )
        }, merged.size, "fixture")
    }

    @Test fun sameStoreNumberAcrossProvidersKeepsBothThumbnailsThroughReorderAndBookmark() {
        val shop = result("mb")
        val library = result("mal")
        val start = published(shop, library)
        assertEquals(2, start.items.size)
        val reordered = start.copy(items = start.items.reversed())
        val first = reordered.withCoverFrom(start, shop, byteArrayOf(1))
        assertNull(first.items.single { it.key == "mal:123" }.coverJpeg)
        val finished = first.withCoverFrom(start, library, byteArrayOf(2))
        assertArrayEquals(byteArrayOf(1), finished.items.single { it.key == "mb:123" }.toDraft().thumbJpeg)
        assertArrayEquals(byteArrayOf(2), finished.items.single { it.key == "mal:123" }.toDraft().thumbJpeg)
        assertTrue(start.items.all { it.coverJpeg == null })
        assertSame(finished, finished.withCoverFrom(start, shop, byteArrayOf(3)))
    }

    @Test fun removedProviderCannotPaintItsNeighborWithTheSameNumber() {
        val shop = result("mb")
        val library = result("mal")
        val start = published(shop, library)
        val remaining = start.copy(items = start.items.filter { it.key == "mal:123" })
        assertSame(remaining, remaining.withCoverFrom(start, shop, byteArrayOf(1)))
        val finished = remaining.withCoverFrom(start, library, byteArrayOf(2))
        assertArrayEquals(byteArrayOf(2), finished.items.single().coverJpeg)
    }

    @Test fun lateThumbnailCannotChangeAnIdenticalNewSearch() {
        val shop = result("mb")
        val old = published(shop)
        val fresh = published(shop)
        assertEquals(old, fresh)
        assertSame(fresh, fresh.withCoverFrom(old, shop, byteArrayOf(1)))
        assertArrayEquals(byteArrayOf(2), fresh.withCoverFrom(fresh, shop, byteArrayOf(2)).items.single().coverJpeg)
    }

    @Test fun missingEmptyOrAmbiguousCoversLeaveTheResultUnchanged() {
        val shop = result("mb")
        val start = published(shop)
        assertSame(start, start.withCoverFrom(start, shop, null))
        assertSame(start, start.withCoverFrom(start, shop, byteArrayOf()))
        val duplicate = start.copy(items = start.items + start.items)
        assertSame(duplicate, duplicate.withCoverFrom(start, shop, byteArrayOf(1)))
        assertSame(start, start.withCoverFrom(duplicate, shop, byteArrayOf(1)))
    }
}

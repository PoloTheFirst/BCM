// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import org.junit.Assert.*
import org.junit.Test

class LensPageTest {
    private val product = "https://www.suruga-ya.jp/product/detail/ZHORE000000"
    private val encoded = "https%3A%2F%2Fwww.suruga-ya.jp%2Fproduct%2Fdetail%2FZHORE000000"

    @Test fun importsSelectedResultWithoutSendingTrackingOrImageUrlToTheShop() {
        listOf(product, "https://www.google.com/url?q=$encoded&sa=U",
            "https://www.google.com/url?url=$encoded",
            "https://www.google.com/imgres?imgurl=https%3A%2F%2Fexample.com&imgrefurl=$encoded").forEach {
            assertEquals(product, (LensPage.route(it, true) as LensPage.Route.Result).url)
            assertSame(LensPage.Route.Block, LensPage.route(it, false))
        }
    }

    @Test fun blocksUnsafeAmbiguousAndNestedLinks() {
        listOf("javascript:alert(1)", "http://example.com/", "https://a@www.google.com/url?q=$encoded",
            "file:///cache", "content://a.b/path", "https://www.google.com:8080/",
            "https://www.google.com/url?url=$encoded&q=$encoded",
            "https://www.google.com/url?q=https%3A%2F%2Fwww.google.com%2Furl",
            "https://www.google.com/url?url=%23", "https://www.google.com/imgres?imgurl=$encoded",
            "https://www.google.com/url?url=file:///data", "https://127.0.0.1/").forEach {
            assertSame(it, LensPage.Route.Block, LensPage.route(it, true))
        }
    }

    @Test fun searchNavigationIsSeparateFromSelectedLinks() {
        assertSame(LensPage.Route.Search, LensPage.route("https://lens.google.com/v3/upload", false))
        assertSame(LensPage.Route.Search, LensPage.route("https://www.google.com/search?q=hello", true))
        assertSame(LensPage.Route.Block, LensPage.route("https://www.google.com.example.org/url?q=$encoded", false))
    }

    @Test fun nativeImportsUseOnlyUniqueExactProductPagesAndRemoveTracking() {
        val results = LensPage.products(sequenceOf("$product?ref=tracking", product,
            "https://www.google.com/url?q=$encoded", "https://www.suruga-ya.jp/search",
            "https://www.suruga-ya.jp.example.org/product/detail/ZHORE000000", "https://example.org"))
        assertEquals(product, results.single().url)
        assertEquals("Suruga-ya · ZHORE000000", results.single().label)
    }

    @Test fun imageCardsReturnTheirDistinctProductPagesAndNeverTheThumbnail() {
        val related = product.replace("000000", "000001")
        val first = "https://www.google.com/imgres?imgurl=https%3A%2F%2Fcdn.example.org%2Fthumb.jpg&imgrefurl=$encoded&h=512&w=357"
        val results = LensPage.products(sequenceOf(first, first, first.replace("000000", "000001")))
        assertEquals(listOf(product, related), results.map { it.url })
    }

    @Test fun bothDatabaseRoutesGiveOneVerifiedPageAndNoInventedId() {
        val book = "https://www.doujinshi.info/book/blue-sky"
        val hit = LensPage.products(sequenceOf(
            "https://www.doujinshi.info/works/blue-sky?ref=tracking", book,
            "https://www.doujinshi.info/works?query=blue-sky",
        )).single()
        assertEquals(book, hit.url)
        assertEquals("Doujinshi.info · blue-sky", hit.label)
        assertNull(DiscoveryRecord.productPage(hit.url)?.productId)
    }

    @Test fun onlyTheFirstEightDistinctProductLinksAreOfferedInPageOrder() {
        val links = (10..30).map { product.dropLast(2) + it }
        val products = LensPage.products(links.asSequence().flatMap { sequenceOf(it, "$it?tracking=1") })
        assertEquals(links.take(8), products.map { it.url })
    }

    @Test fun oneImageFormNeverAcceptsMarkupOrAFilePath() {
        val html = LensPage.upload("YWJj")
        assertTrue("https://lens.google.com/v3/upload" in html)
        assertTrue("encoded_image" in html && "image/jpeg" in html)
        assertTrue(runCatching { LensPage.upload("'</script>") }.isFailure)
        assertFalse("file:" in html || "content:" in html)
    }

    @Test fun manuallySelectedLinksIncludeReviewPagesButExcludeImagesAndAmbiguousDestinations() {
        val page = "https://publisher.example.org/book?id=1"
        val links = LensPage.sources(sequenceOf(
            "https://www.google.com/search?udm=2", "https://example.org/thumb.JPG?size=200",
            "https://www.google.com/imgres?imgurl=" + "x".repeat(5500) + "&imgrefurl=$encoded",
            "https://www.google.com/url?url=$encoded&q=$encoded", "https://127.0.0.1/", product,
            "https://www.google.com/url?q=https%3A%2F%2Fpublisher.example.org%2Fbook%3Fid%3D1", page
        ))
        assertEquals(listOf(product, page), links.map { it.url })
        assertEquals("publisher.example.org/book?id=1", links.last().label)
    }

    @Test fun settingsPreserveSearchAndTabWithoutReplayingUploadsOrSafetyOverrides() {
        val base = "https://www.google.com/search"
        assertEquals("$base?q=cover%20image&udm=2#view",
            LensPage.refreshSearch("$base?safe=active&q=cover%20image&udm=2&%73afe=off#view"))
        listOf("https://lens.google.com/v3/upload", "https://example.org/search?q=test",
            "$base?safe=active", LensPage.SAFE_SEARCH).forEach { assertNull(LensPage.refreshSearch(it)) }
    }

    @Test fun onlyViewportPointsCanTargetAResult() {
        assertTrue(LensPage.hitTest(.5f, .25f).contains("elementFromPoint"))
        for (x in listOf(-.01f, 1.01f, Float.NaN, Float.POSITIVE_INFINITY))
            assertTrue(runCatching { LensPage.hitTest(x, .1f) }.isFailure)
    }
}

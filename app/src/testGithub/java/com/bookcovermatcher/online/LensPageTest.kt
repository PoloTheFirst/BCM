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
            "https://www.google.com/goto?url=$encoded&gsessionid=discard",
            "https://www.google.com/imgres?imgurl=https%3A%2F%2Fexample.com&imgrefurl=$encoded").forEach {
            assertEquals(product, (LensPage.route(it, true) as LensPage.Route.Result).url)
            assertSame(LensPage.Route.Block, LensPage.route(it, false))
        }
    }

    @Test fun blocksUnsafeAmbiguousAndNestedLinks() {
        listOf("javascript:alert(1)", "http://example.com/", "https://a@www.google.com/url?q=$encoded",
            "file:///cache", "content://a.b/path", "https://www.google.com:8080/",
            "https://www.google.com/url?url=$encoded&q=$encoded",
            "https://www.google.com/goto?url=$encoded&url=$encoded",
            "https://www.google.com/goto?url=$encoded&%75rl=$encoded",
            "https://www.google.com/goto?url=$encoded&q=$encoded",
            "https://www.google.com/goto?q=$encoded",
            "https://www.google.com/goto?url=https%3A%2F%2Fwww.google.com%2Fsearch",
            "https://www.google.com/goto?url=file:///data",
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

    @Test fun allAndImagesKeepOneLandingPageWithoutGoogleSessionOrThumbnail() {
        val goto = "https://www.google.com/goto?url=$encoded&gsessionid=discard"
        val image = "https://www.google.com/imgres?imgrefurl=$encoded&imgurl=https://cdn.example.org/thumbnail"
        assertEquals(product, LensPage.sources(sequenceOf(goto, image)).single().url)
        assertEquals(product, LensPage.products(sequenceOf(goto, image)).single().url)
        val page = "https://publisher.example.org/view?name=title%2Bextra&cover=book.jpg"
        assertEquals(page, LensPage.landingPage("https://www.google.com/goto?url=" +
            java.net.URLEncoder.encode(page, "UTF-8") + "&gsessionid=discard"))
        listOf("thumb.JPG?size=1", "thumb.gif;size=200", "thumb%2Ewebp", "thumb.avif/").forEach {
            assertNull(LensPage.landingPage("https://cdn.example.org/$it"))
        }
        assertNull(LensPage.landingPage("https://www.google.com/goto?url=$encoded.png"))
    }

    @Test fun opaqueGoogleRedirectIsTransientAndOnlyAllowedForTheExactFirstPartyEndpoint() {
        val path = "https://www.google.com/goto?url="
        val opaque = path + "CAES_sample-1234%3D"
        val withSession = "$opaque&gsessionid=token_2-3"
        for (raw in listOf(opaque, withSession)) {
            assertEquals(raw, LensPage.googleRedirect(raw))
            assertNull(LensPage.landingPage(raw))
            assertSame(LensPage.Route.Block, LensPage.route(raw, false))
            assertSame(LensPage.Route.Block, LensPage.route(raw, true))
            assertTrue(LensPage.sources(sequenceOf(raw)).isEmpty())
        }
        listOf(
            opaque.replace("https:", "http:"), opaque.replace("www.", "lens."),
            opaque.replace(".com/", ".com.example.org/"), opaque.replace(".com/", ".com:8443/"),
            opaque.replace("www.", "user@www."), opaque.replace("/goto", "/url"),
            "$opaque#fragment", "$opaque&url=duplicate", "$opaque&q=$encoded",
            "$opaque&gsessionid=", "$withSession&gsessionid=duplicate", "$withSession&other=1",
            "$path$encoded", "$path$product", "${path}CAESshort", opaque + "a".repeat(32769),
        ).forEach { assertNull(LensPage.googleRedirect(it)) }
    }

    @Test fun nativeImportsUseOnlyUniqueExactProductPagesAndRemoveTracking() {
        val results = LensPage.products(sequenceOf("$product?ref=tracking", product,
            "https://www.google.com/url?q=$encoded", "https://www.suruga-ya.jp/search",
            "https://www.suruga-ya.jp.example.org/product/detail/ZHORE000000", "https://example.org"))
        assertEquals(product, results.single().url)
        assertEquals("Suruga-ya · ZHORE000000", results.single().label)
    }

    @Test fun splitCardAliasesRequireTheSameExactProviderListing() {
        val pages = listOf(
            product to listOf("https://www.google.com/goto?url=$encoded%3Fref%3Dcard",
                "https://www.google.com/imgres?imgrefurl=$encoded"),
            "https://minne.com/items/42" to listOf("https://minne.com/items/42?ref=card", "https://www.minne.com/items/42/"),
            "https://booth.pm/ja/items/42" to listOf("https://example.booth.pm/items/42", "https://booth.pm/en/items/42"),
            "https://www.creema.jp/item/42/detail" to listOf("https://tw.creema.net/item/42/detail",
                "https://www.creema.jp/item/42/detail?ref=card"),
        )
        for ((expected, candidates) in pages) {
            assertEquals(expected, LensPage.cardProduct(candidates)?.url)
            assertEquals(expected, LensPage.cardProduct(candidates.reversed())?.url)
        }
        // A single source outside a nested image tile must also have a verified listing route.
        assertEquals(product, LensPage.cardProduct(listOf(product))?.url)
        assertNull(LensPage.cardProduct(listOf("https://publisher.example.org/book/42")))
    }

    @Test fun splitCardsCannotSilentlyDiscardConflictingOrUnverifiedCandidates() {
        val item = "https://minne.com/items/42"
        val aliases = listOf(item, "$item?ref=card")
        for (other in listOf(
            "https://minne.com/items/43", "https://booth.pm/ja/items/42",
            "https://minne.com.example.org/items/42", "https://minne.com/items/42/other",
            "https://www.google.com/goto?url=CAES_sample-1234", "https://example.org/thumbnail.jpg",
            "https://www.google.com/url?q=$item&url=$item", "https://127.0.0.1/items/42", "http://minne.com/items/42",
        )) {
            assertNull(LensPage.cardProduct(aliases + other))
            assertNull(LensPage.cardProduct(listOf(other) + aliases))
        }
        assertNull(LensPage.cardProduct(emptyList()))
        assertNull(LensPage.cardProduct(List(13) { "$item?ref=$it" }))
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

// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import com.bookcovermatcher.ReverseCandidateUi
import com.bookcovermatcher.core.excel.RecordSheet
import com.bookcovermatcher.core.excel.comments.CatalogueField
import com.bookcovermatcher.core.excel.comments.SheetRef
import com.bookcovermatcher.core.online.CandidateDecision
import com.bookcovermatcher.core.online.OnlineFailure
import com.bookcovermatcher.core.online.ProductSearchOutcome
import com.bookcovermatcher.core.online.ProductSearchResult
import com.bookcovermatcher.core.online.reverse.IqdbResultParser
import com.bookcovermatcher.core.online.reverse.SauceNaoResponseParser
import org.junit.Assert.*
import org.junit.Test

class DiscoveryRecordTest {
    private val id = "RJ01234567"
    private val url = "https://www.dlsite.com/maniax/work/=/product_id/$id.html"
    private val link = ReverseCandidateUi(
        key = "url:$url", title = "", author = "", circle = "", sourceUrl = url,
        productId = "", imageUrl = null, evidence = "Source link", providerCount = 1,
        decision = CandidateDecision.SUGGESTED, providerIds = listOf("source-link"), manual = true,
    )
    private fun listing(item: String = id, page: String = url, provider: String = "dl") = ProductSearchResult(
        id = item, title = "From listing", authors = listOf("Artist"), circle = "Circle",
        publishedYear = null, publishers = emptyList(), pageCount = null, languages = emptyList(),
        coverUrl = null, detailUrl = page, source = "DLsite", providerId = provider, priceText = "550円",
    )

    @Test fun aLinkCanCarryAnIdentifierWithoutInventingTheTitle() {
        val clean = DiscoveryRecord.prepare(link.copy(title = "www.dlsite.com"))!!
        assertEquals(id, clean.productId)
        assertEquals("", clean.title)
        assertEquals(url, clean.sourceUrl)
        assertEquals("", DiscoveryRecord.prepare(link.copy(title = url))!!.title)
        assertNull(DiscoveryRecord.prepare(link.copy(decision = CandidateDecision.REJECTED)))
        val ordinary = DiscoveryRecord.prepare(link.copy(sourceUrl = "https://other.example/list?q=$id"))!!
        assertEquals("", ordinary.productId)
        assertEquals("", ordinary.author)
    }

    @Test fun onlyVerifiedHttpsIsTransferred() {
        for (unsafe in listOf("file:///private/work", "http://other.example/x", "https://a@other.example/x", "javascript:bad")) {
            assertNull(DiscoveryRecord.prepare(link.copy(sourceUrl = unsafe)))
            val fields = DiscoveryRecord.prepare(link.copy(sourceUrl = unsafe, title = "Chosen title"))!!
            assertEquals("Chosen title", fields.title)
            assertNull(fields.sourceUrl)
        }
    }

    @Test fun onlyAnExactListingFillsBlanksAndKeepsTheChosenFields() {
        val original = DiscoveryRecord.prepare(link.copy(title = "My title", sourceUrl = "$url?ref=link"))!!
        val record = DiscoveryRecord.enrich(original, ProductSearchOutcome.Found(id, listOf(listing()), 1))!!
        assertEquals("My title", record.title)
        assertEquals("Artist", record.author)
        assertEquals("Circle", record.circle)
        assertEquals("550円", record.price)
        assertNull(record.publisher)
        assertEquals("$url?ref=link", record.sourceUrl)
        assertEquals("From listing", DiscoveryRecord.enrich(original.copy(title = ""),
            ProductSearchOutcome.Found(id, listOf(listing()), null))!!.title)
    }

    @Test fun blockedAmbiguousAndWrongMatchesSupplyNothing() {
        val prepared = DiscoveryRecord.prepare(link)!!
        for (failure in listOf(
            ProductSearchOutcome.Failed(OnlineFailure.BLOCKED, "blocked"),
            ProductSearchOutcome.Empty(id),
            ProductSearchOutcome.Found("other", listOf(listing()), null),
            ProductSearchOutcome.Found(id, listOf(listing(), listing()), null),
            ProductSearchOutcome.Found(id, listOf(listing(item = "RJ00000001")), null),
            ProductSearchOutcome.Found(id, listOf(listing(page = url.replace(id, "RJ00000001"))), null),
            ProductSearchOutcome.Found(id, listOf(listing(provider = "ol")), null),
        )) assertNull(DiscoveryRecord.enrich(prepared, failure))
    }

    @Test fun rawAndEnrichedStoreLinksKeepIsbnShapedProductIdsOutOfIsbn() {
        val sku = "0306406152"
        val route = "https://www.melonbooks.co.jp/detail/detail.php?product_id=$sku"
        val raw = DiscoveryRecord.prepare(link.copy(sourceUrl = route))!!
        val item = listing(sku, route, "mb")
        val enriched = DiscoveryRecord.enrich(raw, ProductSearchOutcome.Found(route, listOf(item), 1))!!
        val sheet = RecordSheet(SheetRef("Books", "sheet.xml"), 0, 2,
            listOf(CatalogueField("ISBN", 0), CatalogueField("Product ID", 1)), false)
        for (candidate in listOf(raw, enriched)) {
            val fields = sheet.initialValues(candidate.title, candidate.author, candidate.circle,
                candidate.sourceUrl, identifier = candidate.productId)
            assertEquals(mapOf(1 to sku), fields)
        }
    }

    @Test fun exactProductRoutesUseOneCanonicalRequestAndPreserveEnteredFields() {
        val products = listOf(
            Triple("mb", "123", "https://www.melonbooks.co.jp/detail/detail.php?product_id=123"),
            Triple("tr", "040000123456", "https://ec.toranoana.jp/tora/ec/item/040000123456/"),
            Triple("sy", "123ABC", "https://www.suruga-ya.jp/product/detail/123ABC"),
            Triple("mal", "12", "https://myanimelist.net/manga/12"),
            Triple("di", "a90B", "https://www.doujinshi.info/book/blue-sky"),
            Triple("eh", "123", "https://e-hentai.org/g/123/0123456789/"),
        )
        for ((provider, key, route) in products) {
            val original = when (provider) {
                "mal" -> "$route/Optional_title?lang=ja"
                "mb" -> "$route&ref=private"
                "di" -> route.replace("/book/", "/works/")
                else -> "$route?ref=private#test"
            }
            val input = DiscoveryRecord.prepare(link.copy(
                sourceUrl = original, author = "Entered author", price = "¥600", publisher = "My publisher",
            ))!!
            val request = DiscoveryRecord.request(input)!!
            assertEquals(provider, request.providerId)
            assertEquals(route, request.query)
            val found = listing(key, route, provider)
            val output = DiscoveryRecord.enrich(input, ProductSearchOutcome.Found(route, listOf(found), 1))!!
            assertEquals("From listing", output.title)
            assertEquals("Entered author", output.author)
            assertEquals("Circle", output.circle)
            assertEquals("¥600", output.price)
            assertEquals("My publisher", output.publisher)
            assertEquals(key, output.productId)
            assertEquals(original, output.sourceUrl)
            for (wrong in listOf(
                ProductSearchOutcome.Found(route, listOf(listing(key, route, "dl")), 1),
                ProductSearchOutcome.Found(route, listOf(listing(key, "https://example.org/", provider)), 1),
                ProductSearchOutcome.Found("a broad title", listOf(found), 1),
                ProductSearchOutcome.Found(route, listOf(found, listing()), 2),
            )) assertNull(DiscoveryRecord.enrich(input, wrong))
        }
    }

    @Test fun onlySupportedUnambiguousProductPagesCanRequestMetadata() {
        for (raw in listOf(
            "https://www.melonbooks.co.jp/detail/detail.php?product_id=12&product_id=13",
            "https://www.melonbooks.co.jp/search/search.php?product_id=12",
            "https://myanimelist.net/redirect?next=https://myanimelist.net/manga/12",
            "https://myanimelist.net.example/manga/12",
            "https://www.suruga-ya.jp/search?search_word=blue",
            "https://e-hentai.org/g/42/",
            "https://nhentai.net/g/123/",
            "https://doujinnomori.com/comics/12",
        )) {
            val candidate = DiscoveryRecord.prepare(link.copy(sourceUrl = raw, title = "Shared title"))!!
            assertNull(raw, DiscoveryRecord.request(candidate))
            assertEquals("", candidate.productId)
        }
    }

    @Test fun sameNumberOnADifferentStoreOrWithADifferentGalleryTokenIsNotTheSameProduct() {
        for ((provider, original, other) in listOf(
            Triple("tr", "https://ec.toranoana.jp/tora/ec/item/123/", "https://ec.toranoana.jp/joshi/ec/item/123/"),
            Triple("eh", "https://e-hentai.org/g/123/aaa1234567/", "https://e-hentai.org/g/123/bbb1234567/"),
            Triple("di", "https://www.doujinshi.info/book/sun", "https://www.doujinshi.info/book/moon"),
        )) {
            val candidate = DiscoveryRecord.prepare(link.copy(sourceUrl = original))!!
            val outcome = ProductSearchOutcome.Found(original, listOf(listing("123", other, provider)), 1)
            assertNull(DiscoveryRecord.enrich(candidate, outcome))
            assertNull(DiscoveryRecord.request(candidate.copy(decision = CandidateDecision.REJECTED)))
        }
    }

    @Test fun iqdbScoresDoNotBecomeTitles() {
        val hits = IqdbResultParser.parsePasted("92% similarity $url\n80% A title https://example.org/page", 1)
        assertEquals("", hits.first().title)
        assertEquals("A title", hits.last().title)
        assertEquals(92.0, hits.first().providerSimilarity!!, 0.01)
    }

    @Test fun aCodeInAKeywordCannotOverrideARealProductUrl() {
        fun hit(urls: String) = SauceNaoResponseParser.parse(
            """{"header":{"status":0},"results":[{"data":{"title":"Mention RJ00000001","ext_urls":[$urls]}}]}""", 1,
        ).hits.single()
        val other = "\"https://example.org/page?ref=RJ00000001\""
        assertEquals("", hit(other).productId)
        val exact = hit("$other,\"$url\"")
        assertEquals(id, exact.productId)
        assertEquals(url, exact.sourceUrl)
    }
}

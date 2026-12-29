// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import com.bookcovermatcher.core.online.*
import com.bookcovermatcher.core.wishlist.MiniJson
import org.junit.Assert.*
import org.junit.Test

/** Synthetic responses only. Nothing in the suite calls a live provider. */
class ExplicitCatalogueSourceTest {
    private val manga = """{"mal_id":42,"title":"Sun","title_japanese":"太陽","authors":[{"name":"A. Kim"}],
        "published":{"from":"2010-10-09T00:00:00"},"url":"https://invalid.example/",
        "images":{"jpg":{"image_url":"https://cdn.myanimelist.net/images/manga/2/57.jpg"}}}"""
    private val book = """{"id":"Ab12","name":{"japanese":"海"},"slug":"sea","date_released":"2020-05-01",
        "cover":"https://external.example/cover","pages":26,"price":700,
        "tags":[{"type":{"slug":"circle"},"name":{"romaji":"Atelier"}}]}"""
    private val link = "https://e-hentai.org/g/42/aa12345678/"
    private val gallery = """<a href="$link"><div class="glink">Sun &amp; Moon</div></a>"""
    private val metadata = MiniJson.write(mapOf("gmetadata" to listOf(mapOf(
        "gid" to 42, "token" to link.trimEnd('/').substringAfterLast('/'),
        "title" to "Sun", "title_jpn" to "太陽",
        "tags" to listOf("group:atelier", "artist:Kim", "language:japanese"), "filecount" to "21",
    ))))

    @Test fun jikanSearchAndMangaLinksAreBoundToTheRequestedRecord() {
        val calls = mutableListOf<String>()
        val api = ExplicitCatalogueSource("mal") { url, body ->
            assertNull(body)
            calls += url
            if ("?q=" in url) """{"data":[$manga]}""" else """{"data":$manga}"""
        }
        val item = (api.search("Sun & Moon", 50) as ProductSearchOutcome.Found).results.single()
        assertEquals("https://api.jikan.moe/v4/manga?q=Sun%20%26%20Moon&limit=25", calls.single())
        assertEquals("太陽", item.title)
        assertEquals("https://myanimelist.net/manga/42", item.detailUrl)
        assertEquals(listOf("A. Kim"), item.authors)
        assertEquals(2010, item.publishedYear)
        assertNotNull(item.coverUrl)
        assertTrue(api.search(item.detailUrl + "/sun?ref=private", 1) is ProductSearchOutcome.Found)
        assertEquals("https://api.jikan.moe/v4/manga/42", calls.last())
        assertTrue(api.search("mal:43", 1) is ProductSearchOutcome.Failed)
        val count = calls.size
        assertTrue(api.search("https://malicious.example/manga/42", 1) is ProductSearchOutcome.Failed)
        assertTrue(api.search("https://myanimelist.net/manga/42/../315", 1) is ProductSearchOutcome.Failed)
        assertEquals(count, calls.size)
    }

    @Test fun bookSlugDetailsAndSearchPreserveFieldsAndRejectForeignCovers() {
        val api = ExplicitCatalogueSource("di") { url, body ->
            assertNull(body)
            when (url) {
                "https://api.doujinshi.info/v1/search?q=%E6%B5%B7" -> """{"data":[$book]}"""
                "https://api.doujinshi.info/v1/book/sea", "https://api.doujinshi.info/v1/book/other" -> """{"data":$book}"""
                else -> error("Unrecognised endpoint")
            }
        }
        val item = (api.search("海", 1) as ProductSearchOutcome.Found).results.single()
        assertEquals("https://www.doujinshi.info/book/sea", item.detailUrl)
        assertEquals("海", item.title)
        assertEquals(26, item.pageCount)
        assertEquals("Atelier", item.circle)
        assertEquals("¥700", item.priceText)
        assertNull(item.coverUrl)
        assertTrue(api.search(item.detailUrl, 1) is ProductSearchOutcome.Found)
        assertTrue(api.search("https://www.doujinshi.info/book/other", 1) is ProductSearchOutcome.Failed)
    }

    @Test fun publicResultsUseOneBoundedMetadataRequestAndNeverFetchThumbnails() {
        val calls = mutableListOf<String>()
        val source = ExplicitCatalogueSource("eh") { url, body ->
            calls += url
            if (body == null) {
                assertEquals("https://e-hentai.org/?f_search=Sun%20%26%20Moon", url)
                gallery.replace("e-hentai.org", "e-hentai.org.example") + gallery + gallery
            } else {
                assertEquals("https://api.e-hentai.org/api.php", url)
                val request = MiniJson.parse(body) as Map<*, *>
                assertEquals("gdata", request["method"])
                assertEquals(listOf(listOf(42.0, "aa12345678")), request["gidlist"])
                metadata
            }
        }
        val item = (source.search("Sun & Moon", 5) as ProductSearchOutcome.Found).results.single()
        assertEquals(2, calls.size)
        assertEquals("太陽", item.title)
        assertEquals("atelier", item.circle)
        assertEquals(listOf("Kim"), item.authors)
        assertEquals(21, item.pageCount)
        assertNull(item.coverUrl)
        assertEquals(link, item.detailUrl)
        assertTrue(source.search(link + "?ref=private", 5) is ProductSearchOutcome.Found)
        assertEquals(3, calls.size)
    }

    @Test fun mismatchedMetadataCannotCreateADirectHitAndPublicTitlesSurviveUnavailableMetadata() {
        val wrong = ExplicitCatalogueSource("eh") { _, _ -> metadata.replace("aa12345678", "bb12345678") }
        assertTrue(wrong.search(link, 5) is ProductSearchOutcome.Failed)
        val source = ExplicitCatalogueSource("eh") { _, body ->
            if (body != null) throw ProductSourceException(OnlineFailure.RATE_LIMITED, "Slow down.")
            gallery
        }
        val hit = (source.search("Sun", 5) as ProductSearchOutcome.Found).results.single()
        assertEquals("Sun & Moon", hit.title)
        assertNull(hit.pageCount)
        assertEquals(OnlineFailure.RATE_LIMITED, (source.search(link, 5) as ProductSearchOutcome.Failed).failure)
    }

    @Test fun gateEmptyAndMalformedResponsesRemainDistinct() {
        fun query(id: String, response: String) = ExplicitCatalogueSource(id) { _, _ -> response }.search("Sun", 3)
        for (id in listOf("eh", "di", "mal")) {
            val gate = query(id, "<title>Access denied</title>") as ProductSearchOutcome.Failed
            assertEquals(OnlineFailure.BLOCKED, gate.failure)
            assertEquals(OnlineFailure.BAD_RESPONSE, (query(id, "<h1>Unrelated</h1>") as ProductSearchOutcome.Failed).failure)
            assertTrue(query(id, if (id == "eh") "<p>No hits found</p>" else """{"data":[]}""") is ProductSearchOutcome.Empty)
        }
    }
}

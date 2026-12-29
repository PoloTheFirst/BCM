// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.core

import com.bookcovermatcher.core.online.*
import com.bookcovermatcher.online.DlsiteSource
import com.bookcovermatcher.online.GoogleBooksSource
import org.junit.Assert.*
import org.junit.Test

class CatalogueLookupTest {
    private fun requests(text: String): Map<String, String> {
        val lookup = CatalogueLookup(text)
        return ProviderCatalog.ALL.mapNotNull { spec -> lookup.requestFor(spec)?.let { spec.id to it } }.toMap()
    }

    private fun links(text: String) = ProviderCatalog.ALL.mapNotNull { spec ->
        runCatching { spec.id to spec.searchUrl(text) }.getOrNull()
    }.toMap()

    @Test fun typedTermsAndCodesOnlyGoToCompatibleSources() {
        assertEquals(mapOf("dl" to "RJ01000003"), requests("ＲＪ－０１０００００３"))
        assertEquals(mapOf("dl" to "BJ01000003"), requests("BJ 01000003"))
        for (circle in listOf("風の森", "Blue Archive")) {
            assertEquals(listOf("dl", "mb", "tr", "eh").associateWith { circle }, requests("circle:$circle"))
        }
        assertEquals(mapOf("ol" to "author:\"A. Kim\"", "gb" to "inauthor:\"A. Kim\"", "eh" to "A. Kim"), requests("author:A. Kim"))
        assertEquals(mapOf("ol" to "author:Kim", "gb" to "inauthor:Kim", "eh" to "Kim"), requests("author:Kim"))
        assertEquals(mapOf("ol" to "isbn:9780547928227", "gb" to "isbn:9780547928227"), requests("978-0-547-92822-7"))
        for (title in listOf("海", "1234")) {
            val providers = listOf("ol", "gb", "dl", "mb", "tr", "eh", "di", "mal")
            assertEquals(providers.associateWith { title }, requests(title))
        }
        val url = GoogleBooksSource().buildUrl("海", 5)
        assertTrue(url.contains("%E6%B5%B7"))
        assertFalse(url.contains("langRestrict"))
    }

    @Test fun shopLinksNeverReachTheOtherCatalogues() {
        val dl = "https://www.dlsite.com/maniax-touch/work/=/product_id/RJ01000003.html"
        assertEquals(mapOf("dl" to dl), links("$dl?ref=foo#top"))
        assertEquals(mapOf("dl" to "RJ01000003"), requests("$dl?ref=foo#top"))
        assertEquals("https://www.dlsite.com/books/work/=/product_id/RJ01000003.html", links("rj-01000003")["dl"])
        val mb = "https://www.melonbooks.co.jp/detail/detail.php?product_id=1234"
        assertEquals(mapOf("mb" to mb), links("$mb&ref=test#more"))
        assertEquals(mapOf("mb" to mb), links("mb:1234"))
        assertEquals(mapOf("nh" to "https://nhentai.net/g/1234/"), links("nh:1234"))
        assertEquals(mapOf("mal" to "https://myanimelist.net/manga/1234"), links("mal:1234"))
        assertTrue(requests("nh:1234").isEmpty())
        assertEquals(mapOf("mb" to mb), requests("$mb&ref=test#more"))
        for (id in listOf("mb", "mal", "sy", "tr")) {
            assertEquals(links("$id:1234"), requests("$id:1234"))
            assertEquals(setOf(id), requests("$id:1234").keys)
        }
        val link = "https://e-hentai.org/g/123/a123456789/"
        assertEquals(mapOf("eh" to link), requests("$link?ref=example#track"))
        assertEquals(mapOf("eh" to link), links("$link?ref=example#track"))
        assertTrue(requests("https://e-hentai.org/g/123/foo/").isEmpty())
        for (bad in listOf(
            "mb:xyz", "mb:RJ01000003", "nh:1234?extra=1", "mal:", dl.replace("https:", "http:"), dl.replace("www.", "user@www."),
            dl.replace(".com", ".com.example"), dl.replace(".com", ".com:8080"),
            "https://www.dlsite.com/redirect?target=$dl", "https://example.org/?private=yes",
            "https://www.melonbooks.co.jp/detail/detail.php?product_id=x",
        )) {
            assertTrue("No API for $bad", requests(bad).isEmpty())
            assertTrue("No browser action for $bad", links(bad).isEmpty())
        }
    }

    private fun fixture() = requireNotNull(javaClass.getResourceAsStream("/fixtures/dlsite_books_search.html"))
        .bufferedReader().use { it.readText() }

    @Test fun exactWorkIsFoundBeyondTheDisplayCapAndSuggestionsAreRejected() {
        val page = fixture()
        assertEquals("RJ01000003", DlsiteSource.parseListing(page, "RJ01000003", 1).single().id)
        assertTrue(DlsiteSource.parseListing(page, "RJ01000009", 5).isEmpty())
        val relative = page.replace("https://www.dlsite.com/", "/")
            .replace("class=\"work_name\"", "data-label='name' class='extra work_name'")
        assertEquals(3, DlsiteResponseParser.parse(relative, 5).size)
    }

    @Test fun aChallengeAnUnrecognisedPageAndAnEmptyListAreDifferentOutcomes() {
        assertThrows(DlsiteResponseParser.AccessGate::class.java) {
            DlsiteResponseParser.parse("<title>Access Denied</title>", 5)
        }
        assertThrows(DlsiteResponseParser.ParseException::class.java) {
            DlsiteResponseParser.parse("<div id='search_result_list'></div>", 5)
        }
        assertThrows(DlsiteResponseParser.ParseException::class.java) {
            DlsiteResponseParser.parse(fixture().replace("product_id/RJ", "product_id/BJ"), 5)
        }
        assertThrows(GoogleBooksResponseParser.ParseException::class.java) {
            GoogleBooksResponseParser.parse("""{"error":{"message":"Denied"}}""", 5)
        }
        assertTrue(GoogleBooksResponseParser.parse("""{"totalItems":0}""", 5).first.isEmpty())
    }

    @Test fun rankAcrossAllCataloguesBeforeTruncating() {
        val shop = DlsiteResponseParser.parse(fixture(), 1).first()
        fun library(title: String) = OpenLibraryResponseParser.parse(
            """{"docs":[{"key":"/works/OL1W","title":"$title"}]}""", 1,
        ).first.single()
        val fromShop = CatalogueLookup(shop.title).rank(listOf(library("No relation"), shop, shop), 1)
        assertEquals(shop.id, fromShop.single().id)
        val fromLibrary = CatalogueLookup("Matching title").rank(listOf(shop, library("Matching title")), 1)
        assertEquals("ol", fromLibrary.single().providerId)
        assertEquals(2, CatalogueLookup(shop.title).rank(listOf(library(shop.title), shop, shop), 5).size)
    }
}

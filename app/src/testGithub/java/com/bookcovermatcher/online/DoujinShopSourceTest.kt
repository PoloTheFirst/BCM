// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import com.bookcovermatcher.core.online.ProductSearchOutcome
import org.junit.Assert.*
import org.junit.Test

class DoujinShopSourceTest {
    private fun surugaItem(key: String, title: String) = (DoujinShopSource("sy") { url ->
        """<meta property="og:url" content="$url">
            <script>{'item_id': '$key', 'item_name': htmlDecode('$title'), 'price': 720}</script>
            <input name="image_m" value="https://cdn.suruga-ya.jp/pics/${key}m.webp">"""
    }.search("https://www.suruga-ya.jp/product/detail/$key", 1) as ProductSearchOutcome.Found).results.single()

    @Test fun surugaSplitsOnlyUnambiguousDoujinCreditsAndPreservesItemFields() {
        for (key in listOf("ZHORE000001", "ZHORO00002")) {
            val item = surugaItem(key, "Sample &amp; Book / 作家Ａ　/　Circle B")
            assertEquals("Sample & Book", item.title)
            assertEquals(listOf("作家Ａ"), item.authors)
            assertEquals("Circle B", item.circle)
            assertEquals("720円", item.priceText)
            assertEquals(key, item.identifier)
            assertEquals("https://www.suruga-ya.jp/product/detail/$key", item.detailUrl)
            assertEquals("https://cdn.suruga-ya.jp/pics/${key}m.webp", item.coverUrl)
        }
    }

    @Test fun surugaLeavesAmbiguousNamesAndOtherCategoriesWhole() {
        val key = "ZHORE000003"
        for ((code, title) in listOf(
            "501000002" to "Book / Writer / Circle",
            "ZHORX00001" to "Book / Writer / Circle",
            key to "Book/Writer/Circle",
            key to "Book / Circle",
            key to "Book / / Circle",
            key to "Book / A / B / Circle",
            key to "Book / A/B / Circle",
            key to "Book / A、B / Circle",
            key to "Book / A & B / Circle",
        )) {
            val item = surugaItem(code, title)
            assertEquals(title, item.title)
            assertTrue(item.authors.isEmpty())
            assertNull(item.circle)
            assertEquals("720円", item.priceText)
        }
    }

    @Test fun surugaRequiresAnItemAndReadsItsPrintedFields() {
        val url = "https://www.suruga-ya.jp/product/detail/501000001"
        var calls = 0
        val shop = DoujinShopSource("sy") {
            calls++
            assertEquals(url, it)
            """<meta property="og:url" content="$url">
               <script>{'item_id': '501000001', 'item_name': htmlDecode('Sample &amp; book'), 'price': 160}</script>
               <input type="hidden" name="image_m" value="https://cdn.suruga-ya.jp/pics/501000001m.webp">"""
        }
        assertTrue(shop.search("keyword", 2) is ProductSearchOutcome.Failed)
        assertTrue(shop.search("https://other.example.org/product/detail/501000001", 2) is ProductSearchOutcome.Failed)
        assertEquals(0, calls)
        val item = (shop.search(url, 2) as ProductSearchOutcome.Found).results.single()
        assertEquals("Sample & book", item.title)
        assertEquals("160円", item.priceText)
        assertEquals(url, item.detailUrl)
        assertTrue(item.coverUrl!!.endsWith("/501000001m.webp"))
        assertEquals(1, calls)
    }

    @Test fun melonbooksReturnsExactProductAndRejectsADifferentCanonicalItem() {
        val url = "https://www.melonbooks.co.jp/detail/detail.php?product_id=1234"
        val shop = DoujinShopSource("mb") {
            """<meta property="og:url" content="$url">
               <meta content="Example book" property="og:title">
               <meta property="og:image" content="https://external.example.org/1.jpg">"""
        }
        val item = (shop.search(url, 1) as ProductSearchOutcome.Found).results.single()
        assertEquals("Example book", item.title)
        assertEquals("1234", item.id)
        assertNull(item.coverUrl)
        assertTrue(shop.search(url + "5", 1) is ProductSearchOutcome.Failed)
    }

    @Test fun toranoanaReadsOnlyScopedItemsAndIgnoresErrorPageRecommendations() {
        val row = """<a href="/tora/ec/item/040011/"><img alt="Book A" src="//ec.toranoana.jp/a.jpg"></a>"""
        var html = """<main><div class="item-list"><a href="https://other.example/">wrong</a>$row$row</div></main>"""
        val shop = DoujinShopSource("tr") { assertTrue(it.endsWith("Star%20Book")); html }
        val item = (shop.search("Star Book", 4) as ProductSearchOutcome.Found).results.single()
        assertEquals("Book A", item.title)
        assertEquals("https://ec.toranoana.jp/tora/ec/item/040011/", item.detailUrl)
        html = "<title>アクセスエラー</title>$html"
        assertTrue(shop.search("Star Book", 4) is ProductSearchOutcome.Failed)
    }
}

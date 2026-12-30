// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import org.junit.Assert.assertEquals
import org.junit.Test

class LensCaptionTest {
    private val auction = "https://auctions.yahoo.co.jp/jp/auction/a123456"
    private val shop = "https://www.suruga-ya.jp/product/detail/ZHORO14531"

    @Test fun quotedZineTitlesRequireCompleteListingCaptions() {
        val caption = "同人誌　「ゆるっと一人旅8　台湾 2024.4」"
        for (url in listOf("https://minne.com/items/39918102", "https://www.creema.jp/item/17616944/detail",
            "https://tw.creema.net/item/17616944/detail")) {
            assertEquals("ゆるっと一人旅8 台湾 2024.4", LensCaption.title(caption, url))
            assertEquals("", LensCaption.title("$caption + 「別冊」", url))
            assertEquals("", LensCaption.title("同人誌「=SUM(A1)」", url))
        }
    }

    @Test fun keepsTheChosenCaptionWithoutShopAdvertisingOrSellerNames() {
        assertEquals("中国嫁日記 同人誌 総集編", LensCaption.title(
            "中国嫁日記　同人誌 総集編｜Yahoo!フリマ（旧PayPayフリマ）", "https://paypayfleamarket.yahoo.co.jp/item/z123",
        ))
        assertEquals("希有馬屋 中国嫁日記 総集編", LensCaption.title(
            "Yahoo!オークション - 希有馬屋 中国嫁日記 総集編", auction,
        ))
        assertEquals("中国嫁日記 同人誌", LensCaption.title(
            "中国嫁日記 同人誌の通販 by えれんs shop｜ラクマ", "https://item.fril.jp/sample",
        ))
    }

    @Test fun keepsOnlyTheQuotedTitleFromAnUnambiguousBoothListing() {
        val caption = "同人誌　「ゆるっと一人旅8　台湾 2024.4」 - puikko - BOOTH"
        for (url in listOf("https://booth.pm/ja/items/5678760", "https://puikko.booth.pm/items/5678760/?ref=shop")) {
            assertEquals("ゆるっと一人旅8 台湾 2024.4", LensCaption.title(caption, url))
            assertEquals("旅 - 続編 2", LensCaption.title("同人誌「旅 - 続編 2」 - puikko - BOOTH", url))
            assertEquals("Blue - Sky", LensCaption.title("Blue - Sky", url))
            for (unsafe in listOf(
                "同人誌「台湾旅行…」 - puikko - BOOTH", "同人誌「台湾旅行」 - puikko",
                "同人誌「台湾旅行」「日本旅行」 - puikko - BOOTH", "同人誌「台湾旅行」 - a - b - BOOTH",
                "同人誌「=SUM(A1)」 - puikko - BOOTH", "同人誌「台湾旅行 - puikko - BOOTH",
            )) assertEquals(unsafe, "", LensCaption.title(unsafe, url))
        }
        for (other in listOf(
            "https://booth.pm.example.org/ja/items/5678760", "https://notbooth.pm/items/5678760",
            "https://booth.pm/ja/items/abc", "https://booth.pm/ja/items/5678760/detail",
            "https://booth.pm/ja/search?q=5678760", "https://puikko.booth.pm/items/%31",
        )) assertEquals(other, "", LensCaption.title(caption, other))
    }

    @Test fun removesAnExplicitTrailingPriceAndPreservesVolumeNumbersAndPunctuation() {
        assertEquals("台湾オタク旅日記 2", LensCaption.title("台湾オタク旅日記 2 | ¥3,000", shop))
        assertEquals("長い旅 2", LensCaption.title("長い旅 2 880円（税込） - 駿河屋", shop))
        assertEquals("長い旅 2", LensCaption.title("長い旅 2 - 駿河屋 ¥880", shop))
        assertEquals("Blue - Sky / 2026", LensCaption.title("Blue - Sky / 2026", shop))
    }

    @Test fun refusesPartialAdsLabelsIdentifiersUnsafeTextAndOversizeCaptions() {
        for (text in listOf(
            "", " ", "Google Lens", "Suruga-ya · ZHORO14531", "MyAnimeList · 99724", "画像", "Visit", "Yahoo!オークション", "駿河屋", "ZHORO14531", "RJ12345678",
            "Result 3", "Image from example.org", "Product image", "Book cover", "Visit page", "minne", "Creema",
            "¥3,000", "720 × 1280", "2026", "www.suruga-ya.jp", "marketplace.jp", "https://example.org/title",
            "中国嫁日記 同人誌…", "希有馬屋 ... 総集編", "日本の ⋯", "Title | Other book", "Title\nAdvertisement",
            "=SUM(A1)", "Title\u202E123", "Title\u0000", "<script>Title", "本".repeat(181), "本".repeat(800),
        )) assertEquals(text, "", LensCaption.title(text, shop))
    }

    @Test fun requiresAPageAndNeverInventsATitleFromItsAddress() {
        for (url in listOf(
            "", "file:///cover", "https://name@shop.example/book", "http://shop.example/book",
            "https://www.google.com/search?q=title", "https://shop.example/", "https://cdn.example/test.JPG?a=1",
        )) assertEquals(url, "", LensCaption.title("A real title", url))
        assertEquals("", LensCaption.title("Book｜Yahoo!フリマ", "https://yahoo.co.jp.example.org/1"))
        assertEquals("", LensCaption.title("", "https://www.doujinshi.info/book/blue-sky"))
    }
}

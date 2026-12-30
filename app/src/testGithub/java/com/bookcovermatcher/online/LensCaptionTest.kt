// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import org.junit.Assert.assertEquals
import org.junit.Test

class LensCaptionTest {
    private val auction = "https://auctions.yahoo.co.jp/jp/auction/a123456"
    private val shop = "https://www.suruga-ya.jp/product/detail/ZHORO14531"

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

    @Test fun removesAnExplicitTrailingPriceAndPreservesVolumeNumbersAndPunctuation() {
        assertEquals("台湾オタク旅日記 2", LensCaption.title("台湾オタク旅日記 2 | ¥3,000", shop))
        assertEquals("長い旅 2", LensCaption.title("長い旅 2 880円（税込） - 駿河屋", shop))
        assertEquals("長い旅 2", LensCaption.title("長い旅 2 - 駿河屋 ¥880", shop))
        assertEquals("Blue - Sky / 2026", LensCaption.title("Blue - Sky / 2026", shop))
    }

    @Test fun refusesPartialAdsLabelsIdentifiersUnsafeTextAndOversizeCaptions() {
        for (text in listOf(
            "", " ", "Google Lens", "Suruga-ya · ZHORO14531", "MyAnimeList · 99724", "画像", "Visit", "Yahoo!オークション", "駿河屋", "ZHORO14531", "RJ12345678",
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

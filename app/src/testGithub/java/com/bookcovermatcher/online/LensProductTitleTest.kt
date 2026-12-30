// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.*
import org.junit.Test

class LensProductTitleTest {
    private val minne = "https://minne.com/items/39918102"
    private val creema = "https://www.creema.jp/item/17616944/detail"
    private val caption = "同人誌　「ゆるっと一人旅8　台湾 2024.4」"
    private val expected = "ゆるっと一人旅8 台湾 2024.4"

    private fun resolve(
        selected: String,
        endpoint: String,
        html: String,
        status: Int = 200,
        mime: String = "text/html; charset=utf-8",
    ): String {
        var closed = false
        val result = LensProductTitle.resolve(selected) { target ->
            assertEquals(if (endpoint == minne) "$minne?_session_init" else endpoint, target.toString())
            object : HttpURLConnection(target) {
                override fun getResponseCode(): Int {
                    assertFalse(instanceFollowRedirects)
                    assertFalse(useCaches)
                    assertNull(getRequestProperty("Authorization"))
                    assertNull(getRequestProperty("Cookie"))
                    assertNull(getRequestProperty("Referer"))
                    assertEquals("GET", requestMethod)
                    assertTrue(connectTimeout in 1..4000 && readTimeout in 1..4000)
                    return status
                }
                override fun getContentType() = mime
                override fun getInputStream() = html.byteInputStream().also {
                    assertEquals(200, status)
                    assertTrue(mime.startsWith("text/html"))
                }
                override fun connect() = error("Unexpected network access")
                override fun usingProxy() = false
                override fun disconnect() { closed = true }
            }
        }
        assertTrue(closed)
        return result
    }

    @Test fun noRequestsForLookalikesRedirectorsOrNonProductPages() {
        for (url in listOf(
            "", "http://minne.com/items/123", "https://minne.com.example.org/items/123",
            "https://minne.com:444/items/123", "https://user@minne.com/items/123",
            "https://booth.pm/search?q=travel", "https://booth.pm/items/%31", "https://evilbooth.pm/items/123",
            "https://creema.jp/item/1/detail/other", "https://www.amazon.co.jp/dp/invalid",
            "https://www.google.com/url?q=$minne", "https://jp.mercari.com/search?keyword=travel",
        )) {
            assertFalse(url, LensProductTitle.supports(url))
            assertEquals("", LensProductTitle.resolve(url) { error("Unknown host or path") })
        }
    }

    @Test fun realSelectedProductMetadataRecoversMissingLensCaption() {
        for ((selected, page) in listOf(
            "$minne?ref=photo#preview" to minne, creema to creema,
            "https://tw.creema.net/item/17616944/detail" to creema,
        )) {
            val html = """
                <head><link rel="canonical" href="$page" data-next-head=""/>
                <meta property="og:title" content="$caption" data-next-head=""/>
                <meta property="og:url" content="$page"></head>
            """.trimIndent()
            assertTrue(LensProductTitle.supports(selected))
            assertEquals(expected, resolve(selected, page, html))
        }
    }

    @Test fun verifiesBoothAndAmazonWithoutInferringTitlesFromSlugs() {
        val booth = "https://booth.pm/ja/items/5678760"
        val shop = "https://puikko.booth.pm/items/5678760"
        val page = """<META CONTENT='$caption - puikko - BOOTH' PROPERTY='og:title'><link href='$booth' rel='canonical'>"""
        assertEquals(expected, resolve(shop, booth, page))
        val amazon = "https://www.amazon.co.jp/dp/4047349550"
        val slug = "https://www.amazon.co.jp/-/en/inaccurate/dp/4047349550?ref=card"
        val link = """<link rel="canonical" href="$amazon">"""
        assertEquals("", resolve(slug, amazon, link))
        val book = """<title>Amazon.co.jp: 中国嫁日記（七） | 井上 純一 | 本</title>"""
        assertEquals("中国嫁日記（七）", resolve(slug, amazon, "$book$link"))
    }

    @Test fun ignoresAdsCommentsScriptsAndOtherPageTitles() {
        val page = """<meta property="og:url" content="$minne">"""
        val title = """<meta content="夏 &amp; 海&#x20;2" property="og:title">"""
        val wrong = """<meta property="og:title" content="Different title">"""
        val ignored = "<!--$wrong--><script>$wrong</script><style>$wrong</style>"
        assertEquals("夏 & 海 2", resolve(minne, minne, "$ignored$page$title</head><body>$wrong"))
        for (html in listOf(
            "$page$title$wrong", "$title", "$page</head><body>$title",
            "$title$page<link rel='canonical' href='$creema'>", "<script>$page$title</script>",
            "$page<meta property='og:title' content='&#61;SUM(A1)'>",
            "$page<meta property='og:title' content='Just a moment...'>",
            " ".repeat(512 * 1024) + page + title,
        )) assertEquals("", resolve(minne, minne, html))
    }

    @Test fun rejectsRedirectsChallengesAndNonHtml() {
        for (status in listOf(301, 302, 307, 308, 403, 429, 503)) assertEquals("", resolve(minne, minne, "", status))
        assertEquals("", resolve(minne, minne, "", mime = "image/jpeg"))
        assertEquals("", LensProductTitle.resolve(minne) { throw IOException() })
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ActivityScenario
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.ui.LensSelection
import com.bookcovermatcher.ui.pickLensResult
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Offline versions of the separate All and Visual matches anchor layouts. */
class LensCardLandingDeviceTest {
    @Test fun selectedPhotoUsesItsOwnLandingPageAndCaptionOrStaysImageOnly() {
        val first = "https://publisher.example.org/book/one"
        val second = "https://publisher.example.org/book/two"
        val last = "https://publisher.example.org/book/four"
        val unrelated = "https://publisher.example.org/unrelated"
        val redirect = "https://www.google.com/goto?url=CAES_synthetic-opaque&amp;gsessionid=sample"
        val image = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='30' height='40'%3E%3C/svg%3E"
        val html = """
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <style>
              body {margin:0; display:grid; grid-template-columns:50vw 50vw; grid-auto-rows:50vh}
              img {display:block; width:48vw; height:36vh}
              [data-preview-id] {position:relative}
              [data-preview-id]::after {content:''; position:absolute; inset:0}
            </style>
            <div>
                <div data-is-server-presized-tile>
                    <span role="button" data-im><div><img alt="Google Lens" src="$image"></div></span>
                </div>
                <a href="/goto?url=$first&amp;gsessionid=discard"><h3>First title</h3></a>
            </div>
            <div data-snc>
                <div data-snf><div data-preview-id>
                    <a style="display:contents" aria-hidden="true" href="/imgres?imgurl=$unrelated&amp;imgrefurl=$second">
                        <div><img alt="Thumbnail" src="$image"></div>
                    </a>
                </div></div>
                <a href="/goto?url=$second&amp;gsessionid=discard">Second title</a>
            </div>
            <div>
                <img alt="Result 3" src="$image">
                <a href="$redirect"><span role="heading">Image only</span></a>
                <a hidden href="$unrelated"></a>
                <a hidden href="/goto?url=$unrelated&amp;url=$second"></a>
                <a hidden href="/imgres?imgurl=$unrelated"></a>
                <a hidden href="https://other.example.org/imgres?imgrefurl=$unrelated"></a>
            </div>
            <div data-lpage="$last">
                ${"<div>".repeat(10)}
                <a href="/imgres?imgurl=$unrelated"><img alt="Last title" src="$image"></a>
                ${"</div>".repeat(10)}
            </div>
        """.trimIndent()
        val script = listOf(
            LensPage.hitTest(.25f, .2f), LensPage.hitTest(.75f, .2f),
            LensPage.hitTest(.25f, .7f), LensPage.hitTest(.75f, .7f), LensPage.RESULT_LINKS,
        ).joinToString(prefix = "[", postfix = "]")
        val json = renderCards(html, script)
        assertFalse(json.contains("discard"))
        assertFalse(json.contains("unrelated"))
        val result = JSONArray(json)
        assertEquals(redirect.replace("&amp;", "&"), LensPage.googleRedirect(result.getJSONObject(2).getString("redirect")))
        assertFalse(result.getJSONArray(4).toString().contains("gsessionid"))
        for (index in listOf(0, 1, 3)) assertFalse(result.getJSONObject(index).has("redirect"))
        fun pages(links: JSONArray) = LensPage.sources(
            (0 until links.length()).asSequence().map { links.getString(it) }
        ).map { it.url }
        listOf("First title", "Second title", "Image only", "Last title").forEachIndexed { i, title ->
            val hit = result.getJSONObject(i)
            assertEquals(4, hit.getJSONArray("box").length())
            assertEquals(title, hit.getString("caption"))
            assertEquals(listOfNotNull(listOf(first, second, null, last)[i]), pages(hit.getJSONArray("links")))
        }
        assertTrue(result.getJSONObject(1).getJSONArray("links").getString(0).contains("/imgres?imgrefurl="))
        assertEquals(listOf(first, second, last), pages(result.getJSONArray(4)))
    }

    @Test fun extractsAccessibleCardTitlesWithoutCrossingIntoNeighbouringResults() {
        val photo = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='30' height='40'%3E%3C/svg%3E"
        val item = "https://shop.example.org/item/1"
        val other = "https://shop.example.org/item/2"
        val html = """
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <style>
              body {margin:0;display:grid;grid-template-columns:50vw 50vw;grid-auto-rows:50vh}
              img {display:block;width:48vw;height:36vh}
            </style>
            <article><a href="$item"><img alt="Book cover" src="$photo"></a>
                <a href="/imgres?imgrefurl=$item" aria-label="中国嫁日記（七）">Visit</a>
            </article>
            <div role="listitem"><img alt="cut off…" aria-label="Full title" src="$photo">
                <a hidden href="/goto?url=$other"></a>
            </div>
            <article><a href="$item"><img alt="Image" src="$photo"></a>
                <a href="$other"><h3>Someone else's title</h3></a>
            </article>
            <article><img alt="No unique destination" src="$photo">
                <a href="$item">Visit</a><a href="$other">Shop</a>
            </article>
        """.trimIndent()
        val script = listOf(
            LensPage.hitTest(.25f, .2f), LensPage.hitTest(.75f, .2f),
            LensPage.hitTest(.25f, .7f), LensPage.hitTest(.75f, .7f),
        ).joinToString(prefix = "[", postfix = "]")
        val results = JSONArray(renderCards(html, script))
        listOf("中国嫁日記（七）", "Full title", "", "").forEachIndexed { i, title ->
            assertEquals(title, results.getJSONObject(i).getString("caption"))
        }
        assertEquals(item, results.getJSONObject(2).getJSONArray("links").getString(0))
        assertEquals(0, results.getJSONObject(3).getJSONArray("links").length())
    }

    @Test fun allAndImagesRecoverOnlyTheTappedProductsFromSplitOrNestedCards() {
        val first = "https://minne.com/items/42"
        val second = "https://booth.pm/ja/items/77"
        fun photo(color: String) = """<img alt="Thumbnail" src="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='10' height='10'%3E%3Crect width='10' height='10' fill='$color'/%3E%3C/svg%3E">"""
        val tile = """<div><div data-is-server-presized-tile>${photo("blue")}</div></div>"""
        val aliases = """<a hidden href="/goto?url=$first?ref=card"></a>
            <a href="/imgres?imgurl=https://example.org/thumb.jpg&amp;imgrefurl=$first"><h3>春色のスケッチ</h3></a>"""
        val html = """
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <style>
              body {margin:0;display:grid;grid-template-columns:50vw 50vw;grid-auto-rows:25vh}
              article,figure {margin:0;overflow:hidden}
              img {display:block;width:45vw;height:18vh}
              h3 {font-size:12px;margin:0}
            </style>
            <article>${photo("red")}$aliases</article>
            <figure>$tile<figcaption><a href="$second">夜の港</a></figcaption></figure>
            <article>${photo("red")}$aliases<a href="https://minne.com/items/43">Different item</a></article>
            <article>${photo("red")}$aliases<a href="https://minne.com.example.org/items/42">Other host</a></article>
            <article>$tile${photo("red")}<a href="$first">Other photo</a></article>
            <article>$tile<nav><a href="$second">Navigation</a></nav></article>
            <article>${photo("red")}$aliases<a href="/goto?url=CAES_synthetic-opaque"></a></article>
            <article>$tile<article><a href="$first">Neighbour</a></article></article>
        """.trimIndent()
        for (url in listOf("https://www.google.com/search", "https://www.google.com/search?udm=2")) {
            val picks = pickEightCards(html, url)
            fun color(item: LensSelection) = requireNotNull(item.image).let { it.getPixel(it.width / 2, it.height / 2) }
            assertEquals(first, picks[0].sources.single().url)
            assertEquals("春色のスケッチ", picks[0].caption)
            assertEquals(android.graphics.Color.RED, color(picks[0]))
            assertEquals(second, picks[1].sources.single().url)
            assertEquals("夜の港", picks[1].caption)
            assertEquals(android.graphics.Color.BLUE, color(picks[1]))
            for (i in 2..7) {
                assertTrue("Missing preview at $i", picks[i].image != null)
                assertTrue("Unexpected source at $i", picks[i].sources.isEmpty())
                assertEquals("", picks[i].caption)
                assertEquals(null, picks[i].redirect)
            }
            val pages = picks.last().sources.map { it.url }
            assertTrue(first in pages && second in pages)
            assertTrue(picks.last().all)
        }
    }

    @Test fun accessiblePhotoAndInlineAliasesKeepOnlyTheirOwnLinkAndUnambiguousCaption() {
        val shop = "https://sample.thebase.in/items/42"
        val item = "https://www.creema.jp/item/71/detail"
        val image = "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='30' height='40'%3E%3C/svg%3E"
        val wrapped = """<span role="img" aria-label="夏の台北"><img alt="Image" src="$image"></span>"""
        val tile = """<div><div data-is-server-presized-tile>$wrapped</div></div>"""
        val html = """
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <style>
              body {margin:0;display:grid;grid-template-columns:50vw 50vw;grid-auto-rows:25vh}
              article,figure {margin:0;overflow:hidden}
              img {display:block;width:45vw;height:18vh}
              h3 {font-size:12px;margin:0}
            </style>
            <figure>$tile<figcaption><a href="$shop">Visit</a></figcaption></figure>
            <article><img src="$image" alt="冬の港" data-lpage="$item"
                data-imgrefurl="https://tw.creema.net/item/71/detail"></article>
            <article>$wrapped<a href="$shop"><h3>Conflicting title</h3></a></article>
            <article><a href="$item"><img src="$image" alt="Image"></a><article><h3>Neighbour</h3></article></article>
            <figure>$tile<img style="display:none" src="$image"><a href="$shop">Visit</a></figure>
            <figure>$tile<span role="img" aria-label="Different photo"></span><a href="$shop">Visit</a></figure>
            <article>$wrapped<a href="$shop">Visit</a><a href="https://other.thebase.in/items/42">Visit</a></article>
            <article><img src="$image" alt="Image"><a href="$shop" aria-label="First title">Visit</a>
                <a href="$shop" aria-label="Different title">Visit</a></article>
        """.trimIndent()
        for (url in listOf("https://www.google.com/search", "https://www.google.com/search?udm=2")) {
            val picks = pickEightCards(html, url)
            val sources = listOf(shop, item, shop, item, null, null, null, shop)
            val captions = listOf("夏の台北", "冬の港", "", "", "", "", "", "")
            for (i in sources.indices) {
                assertTrue("Missing preview at $i", picks[i].image != null)
                assertEquals("Wrong source at $i", listOfNotNull(sources[i]), picks[i].sources.map { it.url })
                assertEquals("Wrong title at $i", captions[i], picks[i].caption)
                assertEquals(null, picks[i].redirect)
            }
            assertTrue(picks.last().all)
        }
    }

    private fun pickEightCards(html: String, url: String): List<LensSelection> =
        withCards<List<LensSelection>>(html, url) { view, done ->
            val items = mutableListOf<LensSelection>()
            fun select(index: Int) {
                if (index == 8) {
                    view.pickLensResult(null, null, { true }) { all -> done.complete(items + all) }
                    return
                }
                val x = if (index % 2 == 0) .2f else .7f
                view.pickLensResult(x, (index / 2) * .25f + .08f, { true }) {
                    items.add(it)
                    select(index + 1)
                }
            }
            select(0)
        }

    private fun renderCards(html: String, script: String): String =
        withCards(html, "https://www.google.com/search") { view, done ->
            view.evaluateJavascript(script) { done.complete(it) }
        }

    private fun <T> withCards(html: String, page: String, ready: (WebView, CompletableFuture<T>) -> Unit): T {
        val done = CompletableFuture<T>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val browser = WebView(activity)
                activity.setContentView(browser)
                browser.settings.blockNetworkLoads = true
                browser.settings.javaScriptEnabled = true
                browser.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        view.postVisualStateCallback(1, object : WebView.VisualStateCallback() {
                            override fun onComplete(requestId: Long) = ready(view, done)
                        })
                    }
                }
                browser.loadDataWithBaseURL(page, html, "text/html", "UTF-8", page)
            }
            return done.get(20, TimeUnit.SECONDS)
        }
    }
}

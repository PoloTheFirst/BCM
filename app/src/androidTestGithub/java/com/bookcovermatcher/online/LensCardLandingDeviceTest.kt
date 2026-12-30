// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ActivityScenario
import com.bookcovermatcher.MainActivity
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
                    <span role="button" data-im><div><img alt="First title" src="$image"></div></span>
                </div>
                <a href="/goto?url=$first&amp;gsessionid=discard">Shop</a>
            </div>
            <div data-snc>
                <div data-snf><div data-preview-id>
                    <a style="display:contents" aria-hidden="true" href="/imgres?imgurl=$unrelated&amp;imgrefurl=$second">
                        <div><img alt="" src="$image"></div>
                    </a>
                </div></div>
                <a href="/goto?url=$second&amp;gsessionid=discard">Second title</a>
            </div>
            <div>
                <img alt="" src="$image">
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
        val done = CompletableFuture<String>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val browser = WebView(activity)
                activity.setContentView(browser)
                browser.settings.blockNetworkLoads = true
                browser.settings.javaScriptEnabled = true
                browser.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        view.postVisualStateCallback(1, object : WebView.VisualStateCallback() {
                            override fun onComplete(requestId: Long) {
                                view.evaluateJavascript(script) { done.complete(it) }
                            }
                        })
                    }
                }
                browser.loadDataWithBaseURL("https://www.google.com/search", html, "text/html", "UTF-8", null)
            }
            val json = done.get(20, TimeUnit.SECONDS)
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
    }
}

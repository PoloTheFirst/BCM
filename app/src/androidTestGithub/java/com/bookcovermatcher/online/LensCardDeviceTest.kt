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
import org.junit.Test

/** A visible Lens card can have its product in a separate, zero-size anchor. No network. */
class LensCardDeviceTest {
    @Test fun readsThePageBehindAnImageCardButNeverTheThumbnailOrAnUnrelatedHiddenLink() {
        val result = CompletableFuture<List<String>>()
        val first = "https://www.suruga-ya.jp/product/detail/ZHORE000001"
        val unrelated = "https://www.suruga-ya.jp/product/detail/ZHORE000002"
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val browser = WebView(activity)
                activity.setContentView(browser)
                browser.settings.blockNetworkLoads = true
                browser.settings.javaScriptEnabled = true
                browser.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        view.evaluateJavascript(LensPage.RESULT_LINKS) { raw ->
                            val urls = JSONArray(raw)
                            val matches = LensPage.products((0 until urls.length()).asSequence().map { urls.getString(it) })
                            result.complete(matches.map { it.url })
                        }
                    }
                }
                browser.loadDataWithBaseURL("https://www.google.com/search", """
                    <button>Sample book</button>
                    <a hidden aria-hidden="true" href="/imgres?imgurl=$unrelated&amp;imgrefurl=$first&amp;w=357"></a>
                    <a hidden href="$unrelated"></a>
                """.trimIndent(), "text/html", "UTF-8", null)
            }
            assertEquals(listOf(first), result.get(15, TimeUnit.SECONDS))
        }
    }
}

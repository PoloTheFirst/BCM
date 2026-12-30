// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ActivityScenario
import androidx.lifecycle.lifecycleScope
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.ui.pickLensResult
import com.bookcovermatcher.ui.watchLensProducts
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
        val card = "https://www.suruga-ya.jp/product/detail/ZHORO46645"
        val longLink = "https://www.suruga-ya.jp/product/detail/ZHORE000003"
        val thumbnail = "https://cdn.example.org/cover.jpg?token=" + "x".repeat(5000)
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
                    <div data-lpage="$card">Rendered product card</div>
                    <div hidden data-lpage="$unrelated">Unrelated hidden card</div>
                    <a hidden href="/imgres?imgurl=$thumbnail&amp;imgrefurl=$longLink"></a>
                    <a hidden href="/imgres?imgurl=$unrelated"></a>
                    <a hidden href="/imgres?imgrefurl=$unrelated&amp;imgrefurl=$first"></a>
                    <a hidden href="https://other.example.org/imgres?imgrefurl=$unrelated"></a>
                """.trimIndent(), "text/html", "UTF-8", null)
            }
            assertEquals(listOf(first, card, longLink), result.get(15, TimeUnit.SECONDS))
        }
    }

    @Test fun scrollingFindsALazyCardAfterInitialChecksWithoutAnotherUpload() {
        val initial = CompletableFuture<List<String>>()
        val late = CompletableFuture<List<String>>()
        val product = "https://www.suruga-ya.jp/product/detail/ZHORE000003"
        val diagnostics = CompletableFuture<String>()
        val loads = java.util.concurrent.atomic.AtomicInteger()
        lateinit var viewer: WebView
        lateinit var watching: Job
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                viewer = WebView(activity)
                activity.setContentView(viewer)
                viewer.settings.blockNetworkLoads = true
                viewer.settings.javaScriptEnabled = true
                viewer.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        loads.incrementAndGet()
                        diagnostics.complete("scheme=" + android.net.Uri.parse(view.url.orEmpty()).scheme +
                            " route=" + LensPage.route(view.url.orEmpty(), false).javaClass.simpleName +
                            " attached=" + view.isAttachedToWindow + " state=" + activity.lifecycle.currentState)
                        watching = activity.lifecycleScope.launch {
                            view.watchLensProducts(initialChecks = listOf(25L)) { matches ->
                                val links = matches.map { it.url }
                                if (!initial.isDone) initial.complete(links)
                                else if (links.isNotEmpty()) late.complete(links)
                            }
                        }
                    }
                }
                viewer.loadDataWithBaseURL("https://www.google.com/search", """
                    <div style="height:12000px">Scroll to load the next card</div>
                    <script>
                    for (let i=0;i<180;i++) {
                        const nav = document.createElement('a');
                        nav.href = '/search?q=' + i;
                        nav.textContent = 'nav';
                        document.body.appendChild(nav);
                    }
                    window.addEventListener('scroll', () => {
                        const item = document.createElement('a');
                        item.hidden = true;
                        item.href = '/imgres?imgrefurl=' + encodeURIComponent('$product');
                        document.body.appendChild(item);
                    }, {once:true});
                    </script>
                """.trimIndent(), "text/html", "UTF-8", "https://www.google.com/search")
            }
            val loaded = diagnostics.get(20, TimeUnit.SECONDS)
            assertEquals(loaded, emptyList<String>(), runCatching { initial.get(8, TimeUnit.SECONDS) }.getOrNull())
            // The initial DOM callback can arrive before Android has presented the first frame.
            val drawn = CompletableFuture<Unit>()
            scenario.onActivity {
                viewer.postVisualStateCallback(1L, object : WebView.VisualStateCallback() {
                    override fun onComplete(requestId: Long) { drawn.complete(Unit) }
                })
            }
            drawn.get(10, TimeUnit.SECONDS)
            val scroll = CompletableFuture<String>()
            scenario.onActivity {
                viewer.evaluateJavascript("window.scrollTo(0,1200); window.scrollY") { scroll.complete(it) }
            }
            val offset = scroll.get(5, TimeUnit.SECONDS)
            val cards = runCatching { late.get(7, TimeUnit.SECONDS) }.getOrNull()
            if (cards == null) {
                val links = CompletableFuture<String>()
                scenario.onActivity {
                    viewer.evaluateJavascript("JSON.stringify([window.scrollY,document.links.length])") {
                        links.complete("$it state=$loaded androidY=${viewer.scrollY} active=${watching.isActive}")
                    }
                }
                org.junit.Assert.fail("Late result missing. Initial scroll=$offset, now=${links.get(3, TimeUnit.SECONDS)}")
            }
            assertEquals(listOf(product), cards)
            assertEquals(1, loads.get())
            scenario.onActivity { watching.cancel() }
        }
    }

    @Test fun pickFromAllAndThenImagesKeepsTheSelectedCardAndVisiblePixelsTogether() {
        val left = "https://publisher.example.org/book?id=9"
        val right = "https://www.suruga-ya.jp/product/detail/ZHORE000002"
        val step = java.util.concurrent.atomic.AtomicReference("page load")
        val results = CompletableFuture<List<com.bookcovermatcher.ui.LensSelection>>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val browser = WebView(activity)
                activity.setContentView(browser)
                browser.settings.blockNetworkLoads = true
                browser.settings.javaScriptEnabled = true
                val resultsHtml = """
                    <meta name="viewport" content="width=device-width,initial-scale=1">
                    <style>body{margin:0;display:flex} img {width:50vw;height:50vh} </style>
                    <div data-lpage="$left"><img src="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='10' height='10'%3E%3Crect width='10' height='10' fill='red'/%3E%3C/svg%3E"></div>
                    <div><a hidden href="/imgres?imgurl=https://cdn.example.org/t.jpg&amp;imgrefurl=$right"></a>
                    <img src="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='10' height='10'%3E%3Crect width='10' height='10' fill='blue'/%3E%3C/svg%3E"></div>
                """.trimIndent()
                fun loadTab(url: String) {
                    browser.loadDataWithBaseURL(url, resultsHtml, "text/html", "UTF-8", url)
                }
                browser.webViewClient = object : WebViewClient() {
                    var first: com.bookcovermatcher.ui.LensSelection? = null
                    val visited = mutableSetOf<String>()
                    override fun onPageFinished(view: WebView, url: String) {
                        if (!visited.add(url)) return
                        step.set("render " + url)
                        view.postVisualStateCallback(1, object : WebView.VisualStateCallback() {
                            override fun onComplete(requestId: Long) {
                                val previous = first
                                if (previous == null) {
                                    step.set("All tab")
                                    view.pickLensResult(.2f, .2f, { true }) { item ->
                                        first = item
                                        view.post { loadTab("https://www.google.com/search?udm=2") }
                                    }
                                } else {
                                    step.set("Images tab")
                                    view.pickLensResult(.7f, .2f, { true }) { second ->
                                        step.set("page links")
                                        view.pickLensResult(null, null, { true }) { all ->
                                            results.complete(listOf(previous, second, all))
                                        }
                                    }
                                }
                            }
                        })
                    }
                }
                loadTab("https://www.google.com/search")
            }
            val (first, second, all) = runCatching { results.get(35, TimeUnit.SECONDS) }
                .getOrElse { throw AssertionError("Failed during " + step.get(), it) }
            assertEquals(left, first.sources.single().url)
            assertEquals(right, second.sources.single().url)
            assertEquals(listOf(left, right), all.sources.map { it.url })
            assertEquals(null, all.image)
            fun center(image: android.graphics.Bitmap) = image.getPixel(image.width / 2, image.height / 2)
            assertEquals(android.graphics.Color.RED, center(requireNotNull(first.image)))
            assertEquals(android.graphics.Color.BLUE, center(requireNotNull(second.image)))
        }
    }
}

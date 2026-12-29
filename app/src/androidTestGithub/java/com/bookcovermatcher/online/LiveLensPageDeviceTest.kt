// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.ui.LensBrowser
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt in only on an empty network-enabled emulator. Sends the bundled synthetic cover to Google.
 * A landing page is not a product match. The deterministic catalogue journey tests the latter.
 */
@RunWith(AndroidJUnit4::class)
class LiveLensPageDeviceTest {
    private fun browser(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) browser(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    @Test fun bundledSyntheticImageReachesResultsWithoutChoosingASource() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveLensPage") == "true")
        assumeTrue(Build.HARDWARE in setOf("ranchu", "goldfish"))
        val inst = InstrumentationRegistry.getInstrumentation()
        val cover = inst.context.assets.open("cover.jpg").use { it.readBytes() }
        val search = ReverseDiscovery.LensSearch(cover, 1L, true)
        val intent = Intent(inst.targetContext, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        assertFalse(inst.targetContext.packageManager.getActivityInfo(requireNotNull(intent.component), 0).exported)
        val imported = AtomicBoolean()
        ActivityScenario.launch<ComponentActivity>(intent).use { screen ->
            screen.onActivity { host ->
                host.setContent {
                    MaterialTheme {
                        LensBrowser(search, { imported.set(true) }, { fail("Unexpected external action") }, {})
                    }
                }
            }
            var result = false
            var stage = "Starting"
            val until = SystemClock.elapsedRealtime() + 45_000L
            while (!result && SystemClock.elapsedRealtime() < until) {
                screen.onActivity { host ->
                    val view = browser(host.window.decorView) ?: return@onActivity
                    val url = view.url ?: return@onActivity
                    if (LensPage.route(url, false) != LensPage.Route.Search) return@onActivity
                    val uri = Uri.parse(url)
                    stage = when {
                        uri.host == "consent.google.com" -> "Consent required"
                        uri.path.orEmpty().startsWith("/sorry") -> "Human verification required"
                        uri.path == "/search" || uri.path == "/uploadbyurl" -> "Search"
                        uri.host == "lens.google.com" -> "Upload"
                        else -> "Different Google page"
                    }
                    result = stage == "Search" && view.progress == 100
                }
                if (stage.endsWith("required")) break
                SystemClock.sleep(250)
            }
            assertTrue("The upload was never submitted", search.submitted)
            assertFalse("No result was tapped", imported.get())
            assertTrue("No finished reverse-image results page. Last stage was $stage.", result)
        }
    }
}

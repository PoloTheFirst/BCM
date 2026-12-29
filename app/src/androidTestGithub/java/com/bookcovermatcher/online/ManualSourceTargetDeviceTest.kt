// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.WorkbookUi
import com.bookcovermatcher.core.online.ProductSearchDataSource
import com.bookcovermatcher.core.online.ProductSearchOutcome
import com.bookcovermatcher.core.online.ProductSearchResult
import com.bookcovermatcher.data.OnlineSearchPrefs
import com.bookcovermatcher.plugins.ActivePlatforms
import com.bookcovermatcher.plugins.editionGroups
import com.bookcovermatcher.ui.OnlineSearchPanel
import com.bookcovermatcher.ui.theme.BookCoverTheme
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Offline emulator with -e launchTest true. The selected catalogue is an in-memory fixture. */
class ManualSourceTargetDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()

    private fun tree(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        repeat(node.childCount) { node.getChild(it)?.let { child -> yieldAll(tree(child)) } }
    }

    private fun useResult() {
        repeat(60) {
            val root = inst.uiAutomation.rootInActiveWindow?.takeIf { it.packageName == inst.targetContext.packageName }
            val label = root?.let { tree(it).firstOrNull { n -> n.text?.toString() == "Use in record" } }
            val button = generateSequence(label) { it.parent }.firstOrNull { it.isEnabled && it.isClickable }
            if (button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return
            if (it % 10 == 9) root?.let { tree(it).firstOrNull { n -> n.isScrollable } }
                ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            SystemClock.sleep(100)
        }
        fail("Could not use the selected source")
    }

    @Test fun delayedLookupCannotRetargetANewWorkbook() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("launchTest") == "true")
        assumeTrue(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish" || Build.MODEL.startsWith("sdk_gphone"))
        val base = inst.targetContext
        val root = Files.createTempDirectory(base.cacheDir.toPath(), "manual-source").toFile()
        val store = base.getSharedPreferences(root.name, Context.MODE_PRIVATE)
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = root
            override fun getSharedPreferences(name: String, mode: Int) = store
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val first = WorkbookUi("Sample.xlsm", "1 KB", "first")
        val second = WorkbookUi("Sample.xlsm", "1 KB", "second")
        val selected = mutableStateOf<WorkbookUi?>(null)
        val started = CountDownLatch(1)
        val switched = CountDownLatch(1)
        val release = CountDownLatch(1)
        val rejected = CountDownLatch(1)
        val opened = LinkedBlockingQueue<Pair<WorkbookUi, String>>()
        val url = "https://www.dlsite.com/books/work/=/product_id/BJ00000001.html"
        val fixture = object : ProductSearchDataSource {
            override val name = "DLsite"
            override fun search(query: String, limit: Int): ProductSearchOutcome {
                started.countDown()
                check(release.await(10, TimeUnit.SECONDS))
                val item = ProductSearchResult(query, "Sample title", emptyList(), publishedYear = null,
                    publishers = emptyList(), pageCount = null, languages = emptyList(), coverUrl = null,
                    detailUrl = url, source = name, providerId = "dl")
                return ProductSearchOutcome.Found(query, listOf(item), 1)
            }
        }
        try {
            val groups = listOf(
                ActivePlatforms(editionGroups.single { it.reverseSources != null }, emptyList()),
                ActivePlatforms(editionGroups.single { g -> g.entries.any { it.id == "dl" } }, listOf(fixture)),
            )
            val prefs = OnlineSearchPrefs(context).apply { enabled = true; setProviderSelected("dl", true) }
            ActivityScenario.launch(MainActivity::class.java).use { screen ->
                screen.onActivity { activity ->
                    val controller = OnlineSearchController(context, scope, prefs, activeGroups = { groups })
                    assertTrue(requireNotNull(controller.discovery).addSourceLink(url, ""))
                    activity.setContent {
                        BookCoverTheme {
                            Surface {
                                Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())) {
                                    val seen = selected.value
                                    if (seen === second) SideEffect { switched.countDown() }
                                    OnlineSearchPanel(
                                        ui = controller.ui.collectAsState().value, controller = controller,
                                        onOpenUrl = {}, onOpenPlugins = {}, bookmarkedKeys = emptySet(),
                                        wishlistedKeys = emptySet(), onToggleBookmark = {}, onAddToWishlist = {},
                                        onBulkAdd = {}, onBookmarkAll = {},
                                        canUseRecord = {
                                            if (seen !== selected.value) rejected.countDown()
                                            seen === selected.value
                                        },
                                        onSourceRecord = if (seen != null) { item -> opened.add(seen to item.title) } else null,
                                    )
                                }
                            }
                        }
                    }
                }
                inst.waitForIdleSync()
                screen.onActivity { selected.value = first }
                useResult()
                assertTrue("lookup started", started.await(5, TimeUnit.SECONDS))
                screen.onActivity { selected.value = second }
                assertTrue("second workbook rendered", switched.await(5, TimeUnit.SECONDS))
                release.countDown()
                assertTrue("late callback rejected", rejected.await(5, TimeUnit.SECONDS))
                assertTrue(opened.isEmpty())
                useResult()
                assertEquals(second to "Sample title", opened.poll(5, TimeUnit.SECONDS))
                assertTrue(opened.isEmpty())
            }
        } finally {
            release.countDown()
            scope.cancel()
            store.edit().commit()
            base.deleteSharedPreferences(root.name)
            root.deleteRecursively()
        }
    }
}

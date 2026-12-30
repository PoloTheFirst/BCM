// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.ui.LensMatchList
import com.bookcovermatcher.ui.LensPickerActions
import com.bookcovermatcher.ui.LensResultControls
import com.bookcovermatcher.ui.theme.BookCoverTheme
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

/** Synthetic controls only. No browser, search, provider, external activity or real image. */
class LensResultsControlsDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val proof = InstrumentationRegistry.getArguments().getString("lensProof") == "true"
    private val events = ConcurrentLinkedQueue<String>()
    private val bounds = AtomicReference<Rect>()
    private val density = AtomicReference<Float>()
    private val products = listOf("DLsite · RJ01234567", "Melonbooks · 123456", "Toranoana · 123456789012",
        "Suruga-ya · 432100", "Doujinshi.info · sample-special-edition", "DLsite · BJ01234567",
        "Melonbooks · 234567", "DLsite · RJ12345678").mapIndexed { i, label ->
        LensPage.Match("https://example.invalid/product/$i", label)
    }

    private fun render(
        screen: ActivityScenario<MainActivity>, width: Int, height: Int, scale: Float, dark: Boolean,
        matches: List<LensPage.Match> = products, tools: Boolean = false,
    ) {
        events.clear()
        screen.onActivity { activity ->
            activity.setContent {
                key(width, height, scale, dark, matches.size) {
                    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                        val d = minOf(constraints.maxWidth.toFloat() / width, constraints.maxHeight.toFloat() / height)
                        CompositionLocalProvider(LocalDensity provides Density(d, scale)) {
                            BookCoverTheme(darkTheme = dark) {
                                var armed by remember { mutableStateOf(false) }
                                var list by remember { mutableStateOf(false) }
                                Surface(Modifier.size(width.dp, height.dp).onGloballyPositioned {
                                    val rect = it.boundsInWindow()
                                    bounds.set(Rect(rect.left.roundToInt(), rect.top.roundToInt(),
                                        rect.right.roundToInt(), rect.bottom.roundToInt()))
                                    density.set(d)
                                }) {
                                    if (list) LensMatchList(matches, { events.add(it) }, { list = false })
                                    else Column(Modifier.fillMaxSize()) {
                                        LensResultControls(matches, checked = true, error = false,
                                            pick = { events.add(it) }, seeAll = { list = true },
                                            external = { events.add("external") }, close = { events.add("close") },
                                            armed = armed, actions = if (!tools) null else {
                                                { LensPickerActions(armed, { armed = !armed },
                                                    { events.add("links") }, { events.add("settings") }) }
                                            })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        inst.waitForIdleSync()
        SystemClock.sleep(250)
    }

    private fun tree(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        repeat(node.childCount) { node.getChild(it)?.let { child -> yieldAll(tree(child)) } }
    }

    private fun nodes() = inst.uiAutomation.rootInActiveWindow?.takeIf { it.packageName == inst.targetContext.packageName }
        ?.let { tree(it).toList() }.orEmpty()

    private fun find(label: String, scroll: Boolean = false): AccessibilityNodeInfo {
        repeat(60) { attempt ->
            val all = nodes()
            all.firstOrNull { it.isVisibleToUser && (it.text?.toString() == label ||
                it.contentDescription?.toString() == label) }?.let { return it }
            if (scroll && attempt % 6 == 5) {
                all.lastOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            }
            SystemClock.sleep(80)
        }
        throw AssertionError("Missing $label")
    }

    private fun control(label: String, scroll: Boolean = false): AccessibilityNodeInfo {
        // Recomposition can detach a label between reading its bounds and resolving its parent.
        repeat(10) {
            generateSequence(find(label, scroll)) { it.parent }
                .firstOrNull { it.isClickable && it.isEnabled }?.let { return it }
            inst.waitForIdleSync()
            SystemClock.sleep(80)
        }
        throw AssertionError("No enabled action for $label")
    }

    private fun click(label: String, scroll: Boolean = false) {
        assertTrue(label, control(label, scroll).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        inst.waitForIdleSync()
    }

    private fun assertSpacing(first: String, second: String, stacked: Boolean) {
        val a = Rect().also { control(first).getBoundsInScreen(it) }
        val b = Rect().also { control(second).getBoundsInScreen(it) }
        val d = density.get()
        assertTrue("48 dp touch targets", minOf(a.height(), b.height()) >= 48 * d - 2)
        val gap = if (stacked) b.top - a.bottom else b.left - a.right
        assertTrue("12 dp separation between $first and $second", gap >= 12 * d - 2)
    }

    /** Only this synthetic surface is captured. The real Lens dialogs remain secure. */
    private fun capture(name: String) {
        if (!proof) return
        SystemClock.sleep(300)
        val area = bounds.get()
        val screen = requireNotNull(inst.uiAutomation.takeScreenshot())
        val frame = Bitmap.createBitmap(screen, area.left, area.top, area.width(), area.height())
        val dir = File(inst.targetContext.cacheDir, "lens-proof").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (frame !== screen) frame.recycle()
        screen.recycle()
    }

    @Test fun directMatchAndEveryListedLinkAreReachable() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            for ((width, height, scale) in listOf(Triple(320, 760, 1.5f), Triple(420, 800, 1f), Triple(640, 320, 1.5f))) {
                for (dark in if (proof) listOf(false, true) else listOf(width == 640)) {
                    val mode = if (dark) "dark" else "light"
                    render(screen, width, height, scale, dark)
                    val first = products.first().label
                    val more = "See all (${products.size})"
                    assertSpacing("Close", "Use Google app", stacked = false)
                    assertSpacing(first, more, stacked = width == 320)
                    capture("$width-$mode-controls")
                    assertTrue(events.isEmpty())
                    click(first)
                    assertEquals(products.first().url, events.poll())
                    click(more)
                    find("8 product matches")
                    assertTrue(events.isEmpty())
                    capture("$width-$mode-list")
                    click(products.last().label, scroll = true)
                    assertEquals(products.last().url, events.poll())
                    click("Back to Lens")
                    find(more)
                    click("Use Google app")
                    click("Close")
                    assertEquals(listOf("external", "close"), events.toList())
                }
            }
        }
    }

    @Test fun cardAndSettingsToolsRemainSeparateAndReachable() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            for (width in listOf(320, 420, 640)) {
                for (scale in listOf(1f, 1.5f)) for (dark in listOf(false, true)) {
                    render(screen, width, 800, scale, dark, tools = true)
                    val labels = listOf("Pick result", "Page links", "SafeSearch")
                    // Switching simulated densities can briefly leave the old accessibility tree
                    // attached. Measure only after two identical frames at the requested width.
                    fun sample() = labels.map { label -> Rect().also { control(label).getBoundsInScreen(it) } }
                    var areas = sample()
                    var stable = false
                    for (attempt in 1..15) {
                        SystemClock.sleep(120)
                        val latest = sample()
                        if (latest == areas && kotlin.math.abs(bounds.get().width() - width * density.get()) <= 2) {
                            stable = true
                            break
                        }
                        areas = latest
                    }
                    val d = density.get()
                    val layout = "width=$width font=$scale dark=$dark density=$d areas=$areas"
                    assertTrue("Unsettled layout $layout", stable)
                    areas.forEachIndexed { i, a ->
                        assertTrue("Touch height", a.height() >= 48 * d - 2)
                        for (b in areas.drop(i + 1)) {
                            assertTrue("Button separation $layout", maxOf(b.left - a.right, b.top - a.bottom) >= 12 * d - 2)
                        }
                    }
                    capture("picker-$width-$scale-$dark")
                    click("Pick result")
                    click("Cancel pick")
                    click("Page links")
                    click("SafeSearch")
                    assertEquals(listOf("links", "settings"), events.toList())
                }
            }
        }
    }

    @Test fun oneMatchIsDirectAndAnEmptyResultOffersThePage() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            render(screen, 320, 760, 1.5f, false, emptyList())
            find("Tap a result below to import its link.")
            assertTrue(events.isEmpty())
            capture("empty")
            render(screen, 320, 760, 1.5f, true, products.take(1))
            find(products.first().label)
            assertFalse(nodes().any { it.text?.toString()?.startsWith("See all") == true })
            capture("single")
            click(products.first().label)
            assertEquals(listOf(products.first().url), events.toList())
        }
    }
}

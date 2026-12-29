// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.data.RemoteOrigin
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import com.bookcovermatcher.ui.theme.BookCoverTheme
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/** Exercise only the home controls. Callbacks never open a file or change a launch preference. */
class HomeWorkbookProof {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val audit = InstrumentationRegistry.getArguments().getString("homeProof") == "true"
    private val open = "Open saved copy"
    private val launch = "Open on launch"
    private val entry = SavedWorkbook(
        "pinned-picker", "Sample 同人誌.xlsm", "Sample 同人誌.xlsm", "xlsm", "sample.xlsm",
        512L, "c".repeat(64), 0L, null, true, sheetCount = 2,
        origin = WorkbookOrigin.GOOGLE_DRIVE,
        remote = RemoteOrigin("sample", accountKey = SelectedDriveFile.GRANT_KEY),
    )

    private fun tree(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        repeat(node.childCount) { node.getChild(it)?.let { child -> yieldAll(tree(child)) } }
    }

    private fun nodes() = inst.uiAutomation.rootInActiveWindow
        ?.takeIf { it.packageName == inst.targetContext.packageName }
        ?.let { tree(it).toList() }.orEmpty()

    private fun assertPinnedSource() {
        val expected = setOf("Google Drive · Google Picker", "Pinned", entry.displayName)
        repeat(32) {
            val labels = nodes().mapNotNull { it.text?.toString() }
            if (labels.containsAll(expected)) return
            SystemClock.sleep(80)
        }
        throw AssertionError("The pinned Picker shortcut must show its source and filename")
    }

    private fun control(label: String, enabled: Boolean, checked: Boolean? = null): AccessibilityNodeInfo {
        val minimum = (48 * inst.targetContext.resources.displayMetrics.density).roundToInt()
        var observed = "missing"
        repeat(32) { attempt ->
            val all = nodes()
            val text = all.firstOrNull { it.text?.toString() == label && it.isVisibleToUser }
            val button = generateSequence(text) { it.parent }.firstOrNull {
                it.isCheckable || it.isClickable || it.className == "android.widget.Button"
            }
            if (button != null) {
                val bounds = Rect().also { button.getBoundsInScreen(it) }
                observed = "enabled=${button.isEnabled}, checked=${button.isChecked}, bounds=$bounds"
                if (button.isEnabled == enabled && (checked == null || button.isChecked == checked)) {
                    if (bounds.width() >= minimum && bounds.height() >= minimum) return button
                    // A partly visible control reports only the intersection with the scroller.
                    button.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
                }
            } else if (attempt % 6 == 5) {
                val belowShortcut = label == open && all.any { it.text?.toString() == launch && it.isVisibleToUser }
                val action = if (belowShortcut) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                    else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                all.firstOrNull { it.isScrollable }?.performAction(action)
            }
            SystemClock.sleep(80)
        }
        throw AssertionError("$label expected enabled=$enabled, checked=$checked, 48dp minimum ($minimum px). Observed $observed")
    }

    private fun tap(label: String, enabled: Boolean, checked: Boolean? = null) {
        val result = control(label, enabled, checked).performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (enabled) assertTrue(label, result)
        inst.waitForIdleSync()
    }

    private fun capture(name: String) {
        if (!audit) return
        SystemClock.sleep(350)
        val dir = File(inst.targetContext.cacheDir, "home-proof").apply { mkdirs() }
        val bitmap = requireNotNull(inst.uiAutomation.takeScreenshot())
        try {
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun pinnedPickerShortcutAndLaunchPreferenceInEachLayout() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            for (dark in if (audit) listOf(false, true) else listOf(false)) {
                val theme = if (dark) "dark" else "light"
                for (workspace in Workspace.entries) {
                    var enabled by mutableStateOf(false)
                    val opened = AtomicReference<SavedWorkbook>()
                    val changed = AtomicReference<Boolean>()
                    screen.onActivity { activity ->
                        activity.setContent {
                            key(theme, workspace) {
                                BookCoverTheme(darkTheme = dark) {
                                    CompositionLocalProvider(LocalWorkspace provides workspace) {
                                        Surface {
                                            Column(
                                                Modifier.fillMaxSize().systemBarsPadding()
                                                    .verticalScroll(rememberScrollState()).padding(WorkspaceSpacing.card),
                                                verticalArrangement = Arrangement.spacedBy(WorkspaceSpacing.content),
                                            ) {
                                                var checked by remember { mutableStateOf(false) }
                                                WorkbookShortcut(entry, enabled) { opened.set(it) }
                                                LaunchWorkbookOption(checked, enabled) {
                                                    checked = it
                                                    changed.set(it)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    inst.waitForIdleSync()
                    assertPinnedSource()
                    tap(open, enabled = false)
                    tap(launch, enabled = false, checked = false)
                    assertNull(opened.get())
                    assertNull(changed.get())

                    screen.onActivity { enabled = true }
                    tap(open, enabled = true)
                    assertEquals(entry, opened.get())
                    assertNull(changed.get())
                    tap(launch, enabled = true, checked = false)
                    assertEquals(true, changed.getAndSet(null))
                    control(launch, enabled = true, checked = true)
                    capture("$theme-${workspace.name.lowercase()}")
                    tap(launch, enabled = true, checked = true)
                    assertEquals(false, changed.get())
                    control(launch, enabled = true, checked = false)
                }
            }
        }
    }
}

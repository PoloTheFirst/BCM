// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.DrivePickerTarget
import com.bookcovermatcher.DriveSourceCheck
import com.bookcovermatcher.MainActivity
import com.bookcovermatcher.core.remote.RemoteFailure
import com.bookcovermatcher.data.googledrive.GoogleDriveImportOutcome
import com.bookcovermatcher.MainViewModel
import com.bookcovermatcher.UiState
import com.bookcovermatcher.data.RemoteOrigin
import com.bookcovermatcher.data.SavedWorkbook
import com.bookcovermatcher.data.WorkbookOrigin
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import com.bookcovermatcher.ui.theme.BookCoverTheme
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Uses a made-up source, never opens a workbook, and fails if the real picker is requested. */
class PickerVerificationDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val stored = 1_745_920_000_000L
    private val rechecked = stored + 120_000L
    private val failed = rechecked + 180_000L
    private val entry = SavedWorkbook(
        "sample", "Sample.xlsm", "Sample.xlsm", "xlsm", "sample.xlsm",
        512L, "a".repeat(64), stored, null, true,
        origin = WorkbookOrigin.GOOGLE_DRIVE,
        remote = RemoteOrigin("sample", checkedAt = stored, syncedAt = stored, accountKey = SelectedDriveFile.GRANT_KEY),
    )

    private fun tree(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        repeat(node.childCount) { node.getChild(it)?.let { child -> yieldAll(tree(child)) } }
    }

    private fun visible(label: String): AccessibilityNodeInfo {
        repeat(100) {
            val root = inst.uiAutomation.rootInActiveWindow
            if (root?.packageName == inst.targetContext.packageName) {
                tree(root).firstOrNull { it.isVisibleToUser && it.text?.toString() == label }?.let { return it }
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("Expected visible source detail: $label")
    }

    private fun stamp(value: Long) = DateFormat.getDateTimeInstance().format(Date(value))

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("pickerProof") != "true") return
        inst.waitForIdleSync()
        val bitmap = requireNotNull(inst.uiAutomation.takeScreenshot())
        try {
            File(inst.targetContext.cacheDir, "$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun checkDetails(dark: Boolean) {
        val theme = if (dark) "dark" else "light"
        val target = DrivePickerTarget(entry)
        val success = DriveSourceCheck(target, 0L, stored, rechecked - 1_000L)
        val receipt = requireNotNull(success.result(
            listOf(entry), GoogleDriveImportOutcome.Imported(entry.id, entry.displayName, true), rechecked,
        ))
        val observed = mutableStateOf(receipt)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = ViewModelProvider(activity)[MainViewModel::class.java]
                activity.setContent {
                    BookCoverTheme(darkTheme = dark) {
                        CompositionLocalProvider(LocalGooglePicker provides { error("No live Picker") }) {
                            Surface(Modifier.systemBarsPadding()) {
                                WorkbookSourceInfo(entry, UiState(sourceChecks = mapOf(entry.id to observed.value)), vm, compact = true)
                            }
                        }
                    }
                }
            }
            val control = generateSequence(visible("Source details")) { it.parent }.first { it.isClickable }
            assertTrue(control.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            visible("Last attempt: ${stamp(rechecked)}")
            visible("Last verified: ${stamp(rechecked)}")
            capture("$theme-success")
            val retry = DriveSourceCheck(target, 0L, receipt.lastVerifiedAt, failed - 1_000L)
            scenario.onActivity { observed.value = retry.checking }
            visible("Checking source…")
            visible("Last verified: ${stamp(rechecked)}")
            scenario.onActivity {
                observed.value = requireNotNull(retry.result(
                    listOf(entry), GoogleDriveImportOutcome.Failed(RemoteFailure.Offline), failed,
                ))
            }
            visible("Unable to check · offline")
            visible("Last attempt: ${stamp(failed)}")
            visible("Last verified: ${stamp(rechecked)}")
            capture("$theme-offline")
        }
    }

    @Test fun lightVerification() = checkDetails(false)
    @Test fun darkVerification() = checkDetails(true)
}

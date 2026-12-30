// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.bookcovermatcher.ui.AppScreen
import com.bookcovermatcher.ui.SharedSourceReview
import com.bookcovermatcher.ui.theme.BookCoverTheme
import com.bookcovermatcher.ui.theme.LocalDisplaySettings
import com.bookcovermatcher.ui.theme.isDark
import com.bookcovermatcher.ui.theme.rememberDisplaySettings

/** Keep the pending handoff across rotation, without persisting private links in a saved state bundle. */
internal class SourceHandoff : ViewModel() {
    val text = mutableStateOf<String?>(null)
    var launchHandled = false
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val handoff: SourceHandoff by viewModels()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receiveSource(intent)
    }

    private fun receiveSource(incoming: Intent) {
        if (BuildConfig.FLAVOR != "github" || incoming.action != Intent.ACTION_SEND || incoming.type != "text/plain") return
        // Ignore streams, HTML, embedded intents and grant flags. No content resolver reads.
        handoff.text.value = runCatching {
            incoming.getCharSequenceExtra(Intent.EXTRA_TEXT)?.takeIf { it.length <= 8192 }?.toString()
        }.getOrNull().orEmpty()
        // Keep the initial routing identity for lifecycle callbacks, never the text, clips or URI grants.
        if (intent === incoming) setIntent(incoming.cloneFilter())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) receiveSource(intent)
        // Android may restore a task with a saved Bundle after reclaiming the process.
        // The new ViewModel needs the chosen workbook again. Rotation keeps the old model.
        if (!handoff.launchHandled) {
            handoff.launchHandled = true
            if (intent.action == Intent.ACTION_MAIN) viewModel.openLaunchWorkbook()
        }
        setContent {
            val display = rememberDisplaySettings()
            val darkTheme = display.mode.isDark()
            SideEffect {
                val style = if (darkTheme) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            BookCoverTheme(darkTheme = darkTheme, colors = display.palette) {
                CompositionLocalProvider(LocalDisplaySettings provides display) {
                    com.bookcovermatcher.ui.WorkspaceProvider { AppScreen(viewModel, lifecycleOwner = this) }
                    com.bookcovermatcher.ui.LensSearchHost(viewModel)
                    handoff.text.value?.let { text ->
                        androidx.compose.runtime.key(text) {
                            SharedSourceReview(viewModel, text) {
                                if (handoff.text.value == text) handoff.text.value = null
                            }
                        }
                    }
                }
            }
        }
    }
}

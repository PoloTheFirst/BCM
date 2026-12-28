// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import com.bookcovermatcher.ui.AppScreen
import com.bookcovermatcher.ui.theme.BookCoverTheme
import com.bookcovermatcher.ui.theme.LocalDisplaySettings
import com.bookcovermatcher.ui.theme.isDark
import com.bookcovermatcher.ui.theme.rememberDisplaySettings

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                    AppScreen(viewModel, lifecycleOwner = this)
                }
            }
        }
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity

/** Shared insets for the scanner, record and provider surfaces in both editions. */
internal object WorkspaceSpacing {
    val nestedPanel = 8.dp
    val content = 12.dp
    val card = 16.dp
    val coverHero = 18.dp
}

@Composable
internal fun WorkspaceActionPair(content: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 300.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content(Modifier.fillMaxWidth().heightIn(min = 52.dp))
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                content(Modifier.weight(1f).heightIn(min = 52.dp))
            }
        }
    }
}

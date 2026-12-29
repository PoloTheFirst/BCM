// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

internal interface DiscoveryLifecycle {
    fun shareCover(context: android.content.Context, google: Boolean) = Unit
    fun reset(note: String? = null)
    fun close()
}

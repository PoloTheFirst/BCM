// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.core.autoscan

/** Shutter state shown below the cover. */
object ScanBadge {
    const val AUTO_ON = "Auto-scan on"
    const val AUTO_ARMED = "Auto-scan armed"
    const val LIVE = "Live"
    const val TAP_TO_START = "Tap Scan to start"

    fun text(t: ScanTick): String = when (t.phase) {
        ScanPhase.FIND_EDGES -> "Show all four corners"
        ScanPhase.PAUSED -> "Next cover in ${t.remainingSeconds} s"
        ScanPhase.HOLD_STILL -> "Hold still…"
        ScanPhase.TOO_DARK -> "Too dark"
        ScanPhase.TOO_BRIGHT -> "Too bright"
        ScanPhase.STABILIZING -> "Stabilizing… ${t.stableCount}/${t.stableTarget}"
        ScanPhase.SAME_COVER -> "Same cover — waiting"
        ScanPhase.CAPTURED -> "Captured ✓"
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.ui

import com.bookcovermatcher.plugins.marketplaceEntries
import org.junit.Assert.*
import org.junit.Test

class PluginPresentationTest {
    @Test fun preservesCategoryNamesAndDisplayOrderIndependentlyOfRegistration() {
        val names = marketplaceEntries.associate { it.slug to it.name }
        val sections = pluginSections.map { (label, ids) -> label to ids.map(names::getValue) }
        assertEquals(listOf(
            "Image search" to listOf("Reverse Image Discovery"),
            "Catalogue search" to listOf("DLsite Fetch", "Ordinary Library Fetch"),
            "Shops and databases" to listOf("Doujin Shop Search", "Explicit Database Search"),
        ), sections)
        assertEquals(names.keys, pluginSections.flatMap { it.second }.toSet())
    }

    @Test fun eachRegisteredToolHasDistinctArtIncludingTheParentAndDemo() {
        val ids = marketplaceEntries.map { it.id } + listOf("bcm.marketplace", "bcm.demo")
        val art = ids.map(PluginArt::forId)
        assertFalse(PluginArt.PLUGIN in art)
        assertEquals(ids.size, art.distinct().size)
        assertEquals(PluginArt.PLUGIN, PluginArt.forId("unfamiliar"))
    }

    @Test fun controlsUseTheirOwnLineOnNarrowScreensOrAtLargeTextSizes() {
        // Enough room for the host's side gutters on both phone widths.
        assertTrue(stackPluginControls(320f - 26f, 1f))
        assertFalse(stackPluginControls(420f - 26f, 1f))
        assertTrue(stackPluginControls(420f - 26f, 1.5f))
    }
}

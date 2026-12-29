// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.core

import com.bookcovermatcher.core.online.*
import org.junit.Assert.*
import org.junit.Test

class GithubDistributionTest {
    @Test fun fullProviderInventoryAndStoredItemsRemainAvailable() {
        assertTrue(DistributionEdition.catalogueEnabled)
        assertEquals(setOf("ol", "gb", "dl", "mb", "sy", "tr", "nh", "eh", "dm", "mal", "di"), ProviderCatalog.ALL.map { it.id }.toSet())
        assertEquals(9, ProviderCatalog.AUTOMATED.size)
        assertEquals(listOf("nh", "dm"), SearchRouting.shortcuts().map { it.id })
        val sources = com.bookcovermatcher.plugins.editionGroups.flatMap { it.createSources() }
        assertEquals(ProviderCatalog.AUTOMATED.map { it.name }, sources.map { it.name })
        assertTrue(DistributionPolicy.showSavedItem("ONLINE_RESULT", "DLsite"))
        assertTrue(DistributionPolicy.showSavedItem("ONLINE_RESULT", null))
    }
}

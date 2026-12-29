// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.plugins

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

/** Use the descriptors in the APK and isolated settings. No downloads are permitted. */
class BundledDescriptorDeviceTest {
    @Test fun restoresTheSelectedLibraryAndHonoursAnExplicitRemoval() = runBlocking {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val dir = File(cache, "catalogue-test-${System.nanoTime()}")
        val parent = editionCatalogue.parent
        val child = "bcm.ordinary-library"
        val expected = marketplaceEntries.map { it.id }.toSet() + parent
        val requests = mutableListOf<String>()
        val offline = PluginCatalogue(parent, editionCatalogue.fetch.keys.associateWith { id ->
            suspend { requests.add(id); Unit }
        }, editionCatalogue.bundled)
        var owner = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        fun open() = PluginManager(
            editionPlugins, PluginSettings(dir) { false }, owner, Dispatchers.Unconfined, catalogue = offline
        )
        try {
            assertEquals(expected, offline.bundled.keys)
            val manager = open()
            assertEquals(expected, manager.imported.value)
            manager.toggle(parent, true)!!.join()
            manager.toggle(child, true)!!.join()
            assertTrue(manager.rows.value.single { it.descriptor.id == child }.contribution is ActivePlatforms)
            owner.cancel()
            owner = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val restored = open()
            assertTrue(restored.rows.value.single { it.descriptor.id == child }.contribution is ActivePlatforms)
            restored.remove(child).join()
            owner.cancel()
            owner = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val reopened = open()
            assertEquals(expected - child, reopened.imported.value)
            assertNull(reopened.rows.value.single { it.descriptor.id == child }.contribution)
            assertTrue(requests.toString(), requests.isEmpty())
        } finally {
            owner.cancel()
            dir.deleteRecursively()
        }
    }
}

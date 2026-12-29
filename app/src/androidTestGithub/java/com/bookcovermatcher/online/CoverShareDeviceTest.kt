// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.bookcovermatcher.OcrUi
import com.bookcovermatcher.data.OnlineSearchPrefs
import com.bookcovermatcher.plugins.ActivePlatforms
import com.bookcovermatcher.plugins.editionGroups
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Test

class CoverShareDeviceTest {
    private val base = InstrumentationRegistry.getInstrumentation().targetContext

    private fun sample() = ByteArrayOutputStream().use {
        val bitmap = Bitmap.createBitmap(32, 48, Bitmap.Config.ARGB_8888)
        try {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it))
            it.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun onlyTheActiveImageIsReadableAndOnlyForReading() {
        val jpeg = sample()
        val resolver = base.contentResolver
        try {
            val send = CoverShareProvider.shareIntent(base, jpeg, google = true)
            val uri = send.clipData!!.getItemAt(0).uri!!
            assertEquals("com.google.android.googlequicksearchbox", send.`package`)
            assertEquals(Intent.ACTION_SEND, send.action)
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags)
            assertEquals("content", uri.scheme)
            assertEquals("image/jpeg", resolver.getType(uri))
            assertArrayEquals(jpeg, resolver.openInputStream(uri)!!.use { it.readBytes() })
            assertThrows(FileNotFoundException::class.java) { resolver.openFileDescriptor(uri, "rw")?.close() }
            val next = CoverShareProvider.shareIntent(base, jpeg, google = false)
            val second = next.clipData!!.getItemAt(0).uri!!
            assertNull(next.`package`)
            assertNotEquals(uri, second)
            assertThrows(FileNotFoundException::class.java) { resolver.openInputStream(uri)?.close() }
            CoverShareProvider.clear()
            assertThrows(FileNotFoundException::class.java) { resolver.openInputStream(second)?.close() }
        } finally {
            CoverShareProvider.clear()
        }
    }

    @Test fun switchingBooksClearsTheLinkAndNeverStartsOcr() {
        val prefix = "cover-test-" + UUID.randomUUID()
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(prefix + name, mode)
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val reverse = ActivePlatforms(editionGroups.single { it.reverseSources != null }, emptyList())
        var installed = listOf(reverse)
        try {
            val prefs = OnlineSearchPrefs(context).apply { enabled = true }
            val controller = OnlineSearchController(context, scope, prefs, activeGroups = { installed })
            controller.onCapture(sample())
            val discovery = requireNotNull(controller.discovery)
            assertFalse(discovery.addSourceLink("https://user@example.org/book", ""))
            assertTrue(discovery.addSourceLink("https://example.org/book", "First"))
            assertEquals("First", controller.ui.value.reverse.candidates.single().title)
            controller.onCapture(sample() + 1.toByte())
            assertTrue(controller.ui.value.reverse.candidates.isEmpty())
            assertEquals(OcrUi.Idle, controller.ui.value.ocr)
            assertEquals("", controller.ui.value.query)
            installed = emptyList()
            controller.refreshCataloguePlugins()
            assertFalse(discovery.addSourceLink("https://example.org/stale", ""))
            assertNull(controller.discovery)
        } finally {
            scope.cancel()
            base.deleteSharedPreferences(prefix + "bookcover_online")
        }
    }
}

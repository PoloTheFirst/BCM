// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.*
import org.junit.Test

class LensNavigationTest {
    private val wrapper = "https://www.google.com/goto?url=CAES_example-token"
    private val shop = "https://shop.example.com/books/12345"

    @Test fun onlyGoogleCanReceiveTheExplicitResolutionRequest() {
        listOf(shop, "$wrapper#other", "$wrapper&url=$shop", wrapper.replace(".com/", ".com.example.org/")).forEach {
            assertNull(LensNavigation.resolve(it) { error("Untrusted request") })
        }
    }

    @Test fun consumesOnlyTheFirstLocationAndClosesTheConnection() {
        fun resolve(response: Int, location: String?): String? {
            var closed = false
            val page = LensNavigation.resolve(wrapper) { target ->
                assertEquals(wrapper, target.toString())
                object : HttpURLConnection(target) {
                    override fun getResponseCode(): Int {
                        assertFalse(instanceFollowRedirects)
                        assertFalse(useCaches)
                        assertTrue(readTimeout > 0 && connectTimeout > 0)
                        return response
                    }
                    override fun getHeaderField(name: String) = if (name == "Location") location else null
                    override fun connect() = error("No real connection")
                    override fun usingProxy() = false
                    override fun disconnect() { closed = true }
                }
            }
            assertTrue(closed)
            return page
        }
        assertEquals(shop, resolve(302, shop))
        assertNull(resolve(200, shop))
        listOf(null, wrapper, "http://shop.example.org/book", "javascript:alert(1)", "$shop.jpg").forEach {
            assertNull(resolve(302, it))
        }
    }

    @Test fun imageTabReusesOnlyTheSearchAndNeverRepostsTheCover() {
        val google = "https://www.google.com"
        val from = "$google/search?vsrid=id&udm=26"
        val to = "$google/search?vsrid=id&query=a%2Bb&udm=2"
        assertEquals(to, LensNavigation.tab(from, "$to&safe=active"))
        assertNull(LensNavigation.tab(from, "https://lens.google.com/v3/upload?vsrid=x"))
        assertNull(LensNavigation.tab(from, "$google/safesearch?q=x"))
        assertNull(LensNavigation.tab(from, "https://example.com/search?q=book"))
        assertNull(LensNavigation.tab(from, "https://www.google.com.au/search?q=book"))
        assertNull(LensNavigation.tab(from, from))
    }
}

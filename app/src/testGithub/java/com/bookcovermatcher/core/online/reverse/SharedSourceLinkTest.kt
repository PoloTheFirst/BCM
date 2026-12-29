// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.core.online.reverse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedSourceLinkTest {
    @Test fun browserTitleAndOnePageAreAccepted() {
        val url = "https://books.example.org/work?item=2&lang=ja#cover"
        assertEquals(url, SourceLink.fromShare(url))
        assertEquals(url, SourceLink.fromShare("Page title\n$url\n"))
        assertEquals("https://books.example.org/%E6%9C%AC", SourceLink.fromShare("https://books.example.org/本"))
    }

    @Test fun malformedOrAmbiguousSharesNeverSelectADestination() {
        val valid = "https://books.example.org/"
        for (raw in listOf(
            "", "unrelated text", "file:///tmp/data", "http://books.example.org", "content://provider/path",
            "javascript:alert(1)", "intent://books.example.org", "https://login@books.example.org",
            "https://books.example.org:8080/", "https://127.0.0.1/", "https://localhost/",
            "$valid\nhttps://example.org/2", "http://example.org $valid", "prefix\u202E $valid",
            valid + "x".repeat(2048), "x".repeat(8192) + " $valid",
        )) assertNull(SourceLink.fromShare(raw))
    }
}

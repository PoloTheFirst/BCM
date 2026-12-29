// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data.googledrive

import com.bookcovermatcher.core.remote.*
import java.net.HttpURLConnection
import java.net.URL
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GoogleDriveTransportTest {
    private class Connection(url: URL, private val status: Int, private val body: String) : HttpURLConnection(url) {
        var disconnected = false
        override fun disconnect() { disconnected = true }
        override fun usingProxy() = false
        override fun connect() {}
        override fun getResponseCode() = status
        override fun getInputStream() = ByteArrayInputStream(body.toByteArray())
    }

    @Test fun noFolderListingInPickerTransportOrSession() {
        assertFalse(RemoteWorkbookSource::class.java.isAssignableFrom(GoogleDriveSource::class.java))
        for (type in listOf(GoogleDriveSource::class.java, GoogleDriveSession::class.java, GoogleDriveFiles::class.java)) {
            assertTrue(type.methods.none { it.name in setOf("listFolder", "list", "listing") })
        }
    }

    @Test fun noRequestIsMadeWithoutAuthorization() = runBlocking {
        val source = GoogleDriveSource("id") { error("Must not connect without a grant") }
        assertEquals(RemoteFailure.AuthRequired, (source.probe("id") as RemoteResult.Err).failure)
    }

    @Test fun invalidAndUnselectedIdsNeverReachTheNetwork() = runBlocking {
        for (id in listOf("", "..", "files/other", "a,b", "x?q=all", "x".repeat(201))) {
            val source = GoogleDriveSource(id) { error("Unexpected request") }
            source.token = "fixture"
            assertEquals(RemoteResult.Err(RemoteFailure.BadRequest), source.probe(id))
        }
        val source = GoogleDriveSource("selected") { error("Unexpected request") }
        source.token = "fixture"
        assertEquals(RemoteResult.Err(RemoteFailure.BadRequest), source.probe("other"))
        val output = ByteArrayOutputStream()
        assertEquals(DownloadOutcome.Failed(RemoteFailure.BadRequest),
            source.download(RemoteItem("other", "book.xlsx", false), output))
        assertEquals(0, output.size())
    }

    @Test fun onlyExactSelectedMetadataAndMediaPathsAreRequested() = runBlocking {
        val id = "file_1-A"
        val connections = mutableListOf<Connection>()
        val source = GoogleDriveSource(id) { url ->
            val body = if (url.query == "alt=media&supportsAllDrives=true") "sample" else
                """{"id":"$id","name":"sample.xlsm","mimeType":"application/octet-stream"}"""
            Connection(url, 200, body).also { connections += it }
        }
        source.token = "fixture"
        val output = ByteArrayOutputStream()
        val result = source.download(RemoteItem(id, "sample.xlsm", false), output)
        assertEquals(DownloadOutcome.Completed(6L), result)
        assertEquals("sample", output.toString("UTF-8"))
        assertEquals(3, connections.size)
        assertTrue(connections.first().url.query.startsWith("fields="))
        assertEquals("alt=media&supportsAllDrives=true", connections[1].url.query)
        assertEquals(connections.first().url.query, connections.last().url.query)
        for (connection in connections) {
            assertTrue(connection.url.query.endsWith("supportsAllDrives=true"))
            assertFalse(connection.useCaches)
            assertEquals("GET", connection.requestMethod)
            assertEquals("https", connection.url.protocol)
            assertEquals("www.googleapis.com", connection.url.host)
            assertEquals("/drive/v3/files/$id", connection.url.path)
            assertEquals("Bearer " + source.token, connection.getRequestProperty("Authorization"))
            assertFalse(connection.instanceFollowRedirects)
            assertTrue(connection.disconnected)
        }
    }

    @Test fun changedVersionBeforeOrDuringDownloadCannotBeCommitted() = runBlocking {
        val item = RemoteItem("id", "file.xlsx", false, sizeBytes = 6L, eTag = "version:1")
        for (changedBefore in listOf(true, false)) {
            var media = 0
            val source = GoogleDriveSource(item.id) { url ->
                val version = if (changedBefore || media > 0) "2" else "1"
                if (url.query.startsWith("alt=media")) {
                    media++
                    Connection(url, 200, "sample")
                } else Connection(url, 200,
                    """{"id":"id","name":"file.xlsx","mimeType":"application/octet-stream","size":"6","version":"$version"}""")
            }
            source.token = "fixture"
            assertEquals(DownloadOutcome.Failed(RemoteFailure.UnexpectedResponse),
                source.download(item, ByteArrayOutputStream()))
            assertEquals(if (changedBefore) 0 else 1, media)
        }
    }

    @Test fun truncatedMediaWithoutContentLengthCannotBeCommitted() = runBlocking {
        val source = GoogleDriveSource("id") { url ->
            if (url.query.startsWith("alt=media")) Connection(url, 200, "short")
            else Connection(url, 200, """{"id":"id","name":"file.xlsx","mimeType":"application/octet-stream","size":"6"}""")
        }
        source.token = "fixture"
        val item = RemoteItem("id", "file.xlsx", false, sizeBytes = 6L)
        assertEquals(DownloadOutcome.Failed(RemoteFailure.UnexpectedResponse),
            source.download(item, ByteArrayOutputStream()))
    }

    @Test fun mismatchedMetadataNeverStartsAMediaRequest() = runBlocking {
        val requests = mutableListOf<URL>()
        val source = GoogleDriveSource("id") { url ->
            requests += url
            Connection(url, 200, """{"id":"other","name":"file.xlsx","mimeType":"application/octet-stream"}""")
        }
        source.token = "fixture"
        val output = ByteArrayOutputStream()
        assertEquals(DownloadOutcome.Failed(RemoteFailure.UnexpectedResponse),
            source.download(RemoteItem("id", "file.xlsx", false), output))
        assertEquals(1, requests.size)
        assertEquals(0, output.size())
    }

    @Test fun expiredAccessIsClearedAndPermissionErrorsRemainDistinct() = runBlocking {
        for ((status, failure) in listOf(401 to RemoteFailure.AuthExpired, 403 to RemoteFailure.PermissionDenied, 404 to RemoteFailure.NotFound, 429 to RemoteFailure.Throttled())) {
            val source = GoogleDriveSource("id") { url -> Connection(url, status, "") }
            source.token = "test-token"
            assertEquals(failure, (source.probe("id") as RemoteResult.Err).failure)
            if (status == 401) assertNull(source.token)
        }
    }

    @Test fun metadataIsRecheckedBeforeAnyMediaDownload() = runBlocking {
        val requests = mutableListOf<URL>()
        val source = GoogleDriveSource("id") { url ->
            requests += url
            Connection(url, 200, "{\"id\":\"id\",\"name\":\"file.xlsx\",\"mimeType\":\"application/vnd.google-apps.spreadsheet\"}")
        }
        source.token = "test-token"
        val output = ByteArrayOutputStream()
        val result = source.download(RemoteItem("id", "file.xlsx", false), output)
        assertEquals(DownloadOutcome.Failed(RemoteFailure.InvalidWorkbook), result)
        assertEquals(1, requests.size)
        assertEquals(0, output.size())
    }
}

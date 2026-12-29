// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import com.bookcovermatcher.core.TestWorkbooks
import com.bookcovermatcher.core.remote.AccessToken
import com.bookcovermatcher.core.wishlist.MiniJson
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class CloudRecordWriterTest {
    private val dir = Files.createTempDirectory("cloud-record").toFile()
    private val library = WorkbookLibrary(dir)
    private val before = workbook("Original")
    private val after = workbook("Revision")
    private val old = (library.import(before.inputStream(), "Books.xlsx") as ImportResult.Added).workbook
    private val revised = (library.saveRecordCopy(after.inputStream(), "Copy.xlsx") as ImportResult.Added).workbook
    private val graph = old.copy(origin = WorkbookOrigin.ONEDRIVE, remote = RemoteOrigin("a!1", accountKey = "example"))
    private val drive = old.copy(origin = WorkbookOrigin.GOOGLE_DRIVE, remote = RemoteOrigin("a1", accountKey = "picker:file"))
    private val token = AccessToken.of("fixture-token")
    private val requests = mutableListOf<Connection>()

    private class Reply(
        val body: ByteArray = byteArrayOf(), val code: Int = 200, val location: String? = null,
        val failure: Exception? = null,
    )
    private class Connection(url: URL, private val reply: Reply) : HttpURLConnection(url) {
        val sent = ByteArrayOutputStream()
        var closed = false
        override fun connect() {}
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun getResponseCode(): Int {
            reply.failure?.let { throw it }
            return reply.code
        }
        override fun getHeaderField(name: String): String? = if (name == "Location") reply.location else null
        override fun getInputStream() = reply.body.inputStream()
        override fun getOutputStream() = sent
    }

    private fun run(
        original: SavedWorkbook, vararg replies: Reply,
        revision: SavedWorkbook = revised, current: () -> Boolean = { true },
    ): CloudRecordResult = runBlocking {
        requests.clear()
        CloudRecordWriter { url ->
            if (requests.size !in replies.indices) throw AssertionError("Unexpected HTTP call")
            Connection(url, replies[requests.size]).also(requests::add)
        }.write(original, revision, library.fileOf(revision), token, current)
    }

    private fun workbook(sheet: String, large: Boolean = false) = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            mapOf(
                "[Content_Types].xml" to "<Types/>",
                "xl/workbook.xml" to TestWorkbooks.workbook(sheet to 1),
                "xl/_rels/workbook.xml.rels" to TestWorkbooks.workbookRels(1),
                "xl/worksheets/sheet1.xml" to "<worksheet/>",
            ).forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name).apply { time = 0L })
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            if (large) {
                zip.setLevel(0)
                zip.putNextEntry(ZipEntry("xl/media/example.bin"))
                zip.write(ByteArray(5_000_000))
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private fun metadata(
        google: Boolean = true, tag: String? = "\"first\"", sha: String? = null,
        id: String = if (google) "a1" else "a!1", name: String = "Books.xlsx",
    ) = Reply(MiniJson.write(mapOf(
        "id" to id, "name" to name, "title" to name, "capabilities" to mapOf("canModifyContent" to true),
        "mimeType" to "application/octet-stream",
        "file" to emptyMap<String, String>(), "eTag" to tag, "etag" to tag, "md5Checksum" to "new-md5",
        "sha256Checksum" to sha,
    )).toByteArray())

    @After fun cleanup() {
        try {
            assertArrayEquals(before, library.fileOf(old).readBytes())
            assertArrayEquals(after, library.fileOf(revised).readBytes())
            assertFalse(dir.listFiles().orEmpty().any { it.name.startsWith("cloud-record-") })
            assertTrue(requests.all { it.closed && !it.instanceFollowRedirects && it.url.protocol == "https" })
        } finally { dir.deleteRecursively() }
    }

    @Test fun driveTagAndChecksum() {
        val next = metadata(tag = "\"second\"", sha = revised.sha256)
        val result = run(drive, metadata(), Reply(before), metadata(), next, next) as CloudRecordResult.Written
        assertEquals("picker:file", result.remote.accountKey)
        assertEquals("a1", result.remote.itemId)
        assertEquals("md5:new-md5", result.remote.eTag)
        assertNotNull(result.remote.syncedAt)
        val put = requests.single { it.requestMethod == "PUT" }
        assertEquals("/upload/drive/v2/files/a1", put.url.path)
        assertEquals("\"first\"", put.getRequestProperty("If-Match"))
        assertArrayEquals(after, put.sent.toByteArray())
        assertTrue(requests.all { it.getRequestProperty("Authorization") == "Bearer fixture-token" })
    }

    @Test fun largeDriveUploadAcceptsOnlyItsOwnSessionAndNeverForwardsCredentials() {
        val bytes = workbook("Large", large = true)
        val copy = (library.saveRecordCopy(bytes.inputStream(), "Larger.xlsx") as ImportResult.Added).workbook
        val first = metadata(sha = old.sha256)
        val next = metadata(tag = "\"second\"", sha = copy.sha256)
        val session = "https://www.googleapis.com/upload/drive/v2/files/a1?uploadType=resumable&upload_id=temporary"
        for (bad in listOf(session.replace("a1?", "a2?"), session.replace("googleapis.com", "example.org"))) {
            assertTrue(run(drive, first, Reply(location = bad), revision = copy) is CloudRecordResult.Failed)
            assertEquals(0, requests.last().sent.size())
        }
        val result = run(drive, first, Reply(location = session), first, next, next, revision = copy)
        assertTrue(result is CloudRecordResult.Written)
        val upload = requests.single { it.url.toString() == session }
        assertEquals("\"first\"", upload.getRequestProperty("If-Match"))
        assertNull(upload.getRequestProperty("Authorization"))
        assertArrayEquals(bytes, upload.sent.toByteArray())
    }

    @Test fun providerShaConfirmsSourceWithoutDownloadingAndRejectsConflictingHash() {
        val first = metadata(sha = old.sha256)
        val next = metadata(tag = "\"second\"", sha = revised.sha256)
        assertTrue(run(drive, first, first, next, next) is CloudRecordResult.Written)
        assertTrue(requests.none { it.url.query?.contains("alt=media") == true })
        assertTrue(run(drive, next) is CloudRecordResult.Failed)
        assertEquals(1, requests.size)
        assertTrue(run(drive, first, next) is CloudRecordResult.Failed)
        assertTrue(requests.none { it.requestMethod == "PUT" })
    }

    @Test fun graphReadsBackTheSameItemAndNeverForwardsBearerToStorage() {
        val first = metadata(false)
        val next = metadata(false, "\"second\"")
        val redirect = Reply(code = 302, location = "https://cdn.example/temporary")
        val result = run(graph, first, redirect, Reply(before), first, next, next, redirect, Reply(after), next)
        assertEquals("\"second\"", (result as CloudRecordResult.Written).remote.eTag)
        val put = requests.single { it.requestMethod == "PUT" }
        assertEquals("/v1.0/me/drive/items/a%211/content", put.url.path)
        assertEquals("\"first\"", put.getRequestProperty("If-Match"))
        assertArrayEquals(after, put.sent.toByteArray())
        for (request in requests) {
            val expected = if (request.url.host == "graph.microsoft.com") "Bearer fixture-token" else null
            assertEquals(expected, request.getRequestProperty("Authorization"))
        }
    }

    @Test fun graphRecoversStorageOnBothVerificationReadsWithoutRepeatingTheWrite() {
        val first = metadata(false, "\"{A12B},1\"")
        val next = metadata(false, "\"{A12B},2\"")
        val temporary = "fixture+temporary"
        val encoded = java.net.URLEncoder.encode(temporary, "UTF-8")
        val personal = "https://my.microsoftpersonalcontent.com/test?tempauth=$encoded"
        val redirect = Reply(code = 302, location = personal)
        val fresh = Reply("""{"id":"a!1","@microsoft.graph.downloadUrl":"https://storage.example/fresh"}""".toByteArray())
        val result = run(graph, first, redirect, Reply(code = 401), Reply(code = 302, location = "https://cdn.example/data"),
            Reply(before), first, next, next, redirect, Reply(code = 403), fresh, Reply(after), next)
        assertTrue(result is CloudRecordResult.Written)
        val put = requests.single { it.requestMethod == "PUT" }
        assertEquals("\"{A12B},1\"", put.getRequestProperty("If-Match"))
        assertArrayEquals(after, put.sent.toByteArray())
        assertTrue(requests[10].url.query.contains("@microsoft.graph.downloadUrl"))
        requests.forEachIndexed { index, call ->
            val expected = when {
                call.url.host == "graph.microsoft.com" -> "Bearer fixture-token"
                index == 3 -> "Bearer $temporary"
                else -> null
            }
            assertEquals(expected, call.getRequestProperty("Authorization"))
        }
    }

    @Test fun graphRejectedOrIncompleteVerificationNeverAuthorizesAnUpload() {
        val first = metadata(false)
        val redirect = Reply(code = 302, location = "https://cdn.example/data")
        val fresh = Reply("""{"id":"a!1","@microsoft.graph.downloadUrl":"https://storage.example/fresh"}""".toByteArray())
        val failures = listOf(
            listOf(redirect, Reply(code = 401), fresh, Reply(code = 403)),
            listOf(Reply(code = 401), Reply(code = 302, location = "https://cdn.example/metadata")),
            listOf(Reply(code = 302, location = "https://cdn.example:8443/data")),
            listOf(Reply(before.copyOf(before.size - 1))),
            listOf(Reply(before + 1.toByte())),
            listOf(Reply(before.clone().apply { this[0] = 0 })),
        )
        for (replies in failures) {
            assertTrue(run(graph, first, *replies.toTypedArray()) is CloudRecordResult.Failed)
            assertEquals(1 + replies.size, requests.size)
            assertTrue(requests.none { it.requestMethod == "PUT" })
        }
    }

    @Test fun graphUnconfirmedReadbackIsUncertainAndNeverRetriesThePut() {
        val first = metadata(false)
        val next = metadata(false, "\"second\"")
        val rejected = Reply(code = 401)
        val result = run(graph, first, Reply(before), first, next, next, rejected, rejected)
        assertTrue((result as CloudRecordResult.Failed).message.contains("Could not confirm"))
        assertTrue(result.mayHaveWritten)
        assertEquals(1, requests.count { it.requestMethod == "PUT" })
    }

    @Test fun badMetadataBytesOrGenerationStopBeforeUpload() {
        for (bad in listOf(metadata(tag = null), metadata(tag = "*"), metadata(tag = "W/\"weak\""),
            metadata(id = "other"), metadata(name = "Books.csv"), Reply(code = 403))) {
            assertTrue(run(drive, bad) is CloudRecordResult.Failed)
            assertTrue(requests.none { it.requestMethod == "PUT" })
        }
        assertTrue(run(drive, metadata(), Reply(after)) is CloudRecordResult.Failed)
        assertTrue(run(drive, metadata(), Reply(before), metadata(tag = "\"changed\"")) is CloudRecordResult.Failed)
        var checks = 0
        assertTrue(run(drive, metadata(), Reply(before), metadata(), current = { ++checks == 1 }) is CloudRecordResult.Failed)
        assertEquals(2, checks)
        assertTrue(requests.none { it.requestMethod == "PUT" })
    }

    @Test fun wrongLocalDigestFormatAndLegacyAccountNeverStartNetwork() {
        assertTrue(run(old) is CloudRecordResult.Failed)
        assertTrue(run(drive.copy(remote = RemoteOrigin("a1", accountKey = "legacy"))) is CloudRecordResult.Failed)
        assertTrue(run(drive, revision = revised.copy(format = "xlsm")) is CloudRecordResult.Failed)
        assertTrue(run(drive, revision = revised.copy(sha256 = "wrong")) is CloudRecordResult.Failed)
    }

    @Test fun conflictsUploadRedirectsAndAmbiguousResultsNeverRetry() {
        for (code in listOf(401, 403, 404, 409, 410, 412, 307, 503)) {
            val result = run(drive, metadata(), Reply(before), metadata(),
                Reply("private error".toByteArray(), code, "https://unexpected.example")) as CloudRecordResult.Failed
            assertFalse(result.message.contains("private"))
            assertEquals(code in listOf(307, 503), result.mayHaveWritten)
            assertEquals(1, requests.count { it.requestMethod == "PUT" })
            assertEquals(4, requests.size)
        }
        val wrong = metadata(sha = old.sha256)
        assertTrue(run(drive, metadata(), Reply(before), metadata(), wrong, wrong) is CloudRecordResult.Failed)
        assertTrue(run(drive, metadata(), Reply(before), metadata(), metadata(id = "other")) is CloudRecordResult.Failed)
    }

    @Test fun transportLossIsUncertainOnlyOnceTheContentPutStarts() {
        val beforeUpload = metadata(sha = old.sha256)
        val lost = Reply(failure = java.io.IOException("private response"))
        val rejected = run(drive, beforeUpload, lost) as CloudRecordResult.Failed
        assertFalse(rejected.mayHaveWritten)
        assertTrue(requests.none { it.requestMethod == "PUT" })
        val accepted = metadata(tag = "\"second\"", sha = revised.sha256)
        for (replies in listOf(listOf(lost), listOf(accepted, lost), listOf(accepted, metadata(id = "wrong")),
            listOf(accepted, Reply(code = 412)))) {
            val result = run(drive, beforeUpload, beforeUpload, *replies.toTypedArray()) as CloudRecordResult.Failed
            assertTrue(result.mayHaveWritten)
            assertFalse(result.message.contains("private"))
            assertArrayEquals(after, requests.single { it.requestMethod == "PUT" }.sent.toByteArray())
        }
    }

    @Test fun cancellationAfterSendingStillReportsTheRiskWithoutAnotherUpload() = runBlocking {
        val first = metadata(sha = old.sha256)
        val replies = listOf(first, first, Reply(failure = kotlinx.coroutines.CancellationException()))
        val changes = mutableListOf<Boolean>()
        val writer = CloudRecordWriter { url -> Connection(url, replies[requests.size]).also(requests::add) }
        try {
            writer.writeTracking(drive, revised, library.fileOf(revised), token, { true }) { changes.add(it) }
            fail("Cancellation was swallowed")
        } catch (_: kotlinx.coroutines.CancellationException) {
            assertEquals(listOf(true), changes)
            assertArrayEquals(after, requests.single { it.requestMethod == "PUT" }.sent.toByteArray())
        }
    }
}

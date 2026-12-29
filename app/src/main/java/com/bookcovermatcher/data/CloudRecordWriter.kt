// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import com.bookcovermatcher.core.remote.AccessToken
import com.bookcovermatcher.core.remote.DownloadOutcome
import com.bookcovermatcher.core.remote.GraphUrls
import com.bookcovermatcher.core.remote.RemoteFailure
import com.bookcovermatcher.core.wishlist.MiniJson
import com.bookcovermatcher.data.googledrive.SelectedDriveFile
import com.bookcovermatcher.data.onedrive.GraphHttp
import com.bookcovermatcher.data.onedrive.WorkbookDownloadValidator
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

sealed interface CloudRecordResult {
    data class Written(val remote: RemoteOrigin) : CloudRecordResult
    /** A lost acknowledgement is distinct from a rejection before any content could change. */
    data class Failed(val message: String, val mayHaveWritten: Boolean = false) : CloudRecordResult
}

/**
 * Explicit writeback only. No file creation, name-based lookup, overwrite fallback or automatic retry.
 * Drive v2 exposes the strong entity tag missing from the v3 file projection. Graph's direct content
 * endpoint does not document an atomic final comparison, so recheck immediately before sending too.
 */
class CloudRecordWriter(
    private val connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    private companion object {
        const val DRIVE = "https://www.googleapis.com"
        const val CONFLICT = "The cloud file changed. Save a separate copy before rescanning the original."
        const val UNCERTAIN = "Could not confirm the cloud update. Check the original before retrying or save a separate copy."
        const val ACCESS = "Check the account and allow editing this workbook before trying again."
        const val INVALID = "Choose a verified Excel revision and its linked cloud original."
        const val UNAVAILABLE = "The linked workbook is unavailable. Reopen it from the cloud."
        const val UNSAFE = "The provider did not supply a usable version. Save a separate copy or rescan."
    }

    private class Stop(val reason: String) : Exception()
    private data class Version(val tag: String, val remote: RemoteOrigin, val sha256: String?)

    suspend fun write(
        original: SavedWorkbook,
        revised: SavedWorkbook,
        file: File,
        grant: AccessToken,
        isCurrent: () -> Boolean = { true },
    ): CloudRecordResult = writeTracking(original, revised, file, grant, isCurrent) {}

    /** The caller also needs to know about an in-flight PUT when cancellation prevents a result. */
    internal suspend fun writeTracking(
        original: SavedWorkbook, revised: SavedWorkbook, file: File, grant: AccessToken,
        isCurrent: () -> Boolean, onCommitRisk: (Boolean) -> Unit,
    ): CloudRecordResult = withContext(Dispatchers.IO) {
        var sent = false
        try {
            val remote = original.remote ?: throw Stop(INVALID)
            val google = SelectedDriveFile.isPickerLink(original)
            if ((!google && original.origin != WorkbookOrigin.ONEDRIVE) || remote.accountKey.isNullOrBlank() ||
                grant.reveal().isBlank() || grant.reveal().any { it.isISOControl() }) throw Stop(ACCESS)
            if (original.format !in WorkbookLibrary.SUPPORTED || revised.format != original.format ||
                original.id == revised.id || original.sha256 == revised.sha256 ||
                !file.isFile || file.length() != revised.sizeBytes || revised.sizeBytes <= 0L ||
                remote.itemId in listOf("", ".", "..") || remote.itemId.any { it == '/' || it == '\\' || it.isISOControl() })
                throw Stop(INVALID)
            if (!google && revised.sizeBytes > 250_000_000L) throw Stop("OneDrive direct updates support files up to 250 MB.")
            val id = GraphUrls.encodeItemId(remote.itemId)
            val meta = if (google) "$DRIVE/drive/v2/files/$id?supportsAllDrives=true&fields=" +
                "id,title,mimeType,capabilities(canModifyContent),labels(trashed),etag,modifiedDate,version,md5Checksum,sha256Checksum,fileSize"
                else GraphUrls.item(remote.itemId)
            val content = if (google) "$DRIVE/drive/v2/files/$id?alt=media&supportsAllDrives=true"
                else GraphUrls.content(remote.itemId)
            suspend fun downloadHash(length: Long): String? {
                if (!google) return graphHash(remote.itemId, grant, length)
                return request(content, grant) { connection ->
                    checkStatus(connection.responseCode)
                    WorkbookSourceStatus.documentHash(connection.inputStream, length)
                }
            }
            val mime = if (original.format == "xlsm") "application/vnd.ms-excel.sheet.macroEnabled.12"
                else "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

            // A private snapshot pins the reviewed bytes even if the library file is swapped during I/O.
            val snapshot = File.createTempFile("cloud-record-", ".tmp", file.parentFile)
            try {
                file.inputStream().use { input -> snapshot.outputStream().use { input.copyTo(it) } }
                if (WorkbookSourceStatus.documentHash(snapshot.inputStream(), revised.sizeBytes) != revised.sha256 ||
                    WorkbookDownloadValidator.validate(snapshot, "revision.${revised.format}") != null) throw Stop(INVALID)
                ensureActive()
                if (!isCurrent()) throw Stop(CONFLICT)
                val before = metadata(meta, grant, google, remote, original.format)
                // Drive v2 exposes SHA-256 for stored binaries. Otherwise compare the exact downloaded bytes.
                val cloudHash = before.sha256 ?: downloadHash(original.sizeBytes)
                if (!original.sha256.equals(cloudHash, ignoreCase = true)) throw Stop(CONFLICT)

                var destination = if (google) "$DRIVE/upload/drive/v2/files/$id?uploadType=media&supportsAllDrives=true" else content
                val resumable = google && revised.sizeBytes > 5_000_000L
                if (resumable) {
                    if (!isCurrent()) throw Stop(CONFLICT)
                    destination = initiate(destination.replace("uploadType=media", "uploadType=resumable"),
                        grant, before.tag, mime, revised.sizeBytes)
                }
                val latest = metadata(meta, grant, google, remote, original.format)
                if (latest.tag != before.tag ||
                    latest.sha256?.let { !it.equals(original.sha256, true) } == true) throw Stop(CONFLICT)
                ensureActive()
                if (!isCurrent()) throw Stop(CONFLICT)
                request(destination, if (resumable) null else grant) { connection ->
                    connection.requestMethod = "PUT"
                    connection.doOutput = true
                    connection.setFixedLengthStreamingMode(revised.sizeBytes)
                    connection.setRequestProperty("Content-Type", mime)
                    connection.setRequestProperty("If-Match", before.tag)
                    sent = true
                    onCommitRisk(true)
                    connection.outputStream.use { output ->
                        snapshot.inputStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    val status = connection.responseCode
                    // Only a direct rejection of this PUT rules out a change. A failed GET after
                    // an accepted upload cannot prove the original stayed untouched.
                    if (status in listOf(401, 403, 404, 409, 410, 412)) {
                        sent = false
                        onCommitRisk(false)
                    }
                    checkStatus(status)
                    if (json(connection)["id"] != remote.itemId) throw Stop(UNCERTAIN)
                }
                val after = metadata(meta, grant, google, remote, original.format)
                if (after.remote.sizeBytes?.let { it != revised.sizeBytes } == true) throw Stop(UNCERTAIN)
                if (after.sha256 != null) {
                    if (!after.sha256.equals(revised.sha256, true)) throw Stop(UNCERTAIN)
                } else if (downloadHash(revised.sizeBytes) != revised.sha256 ||
                    metadata(meta, grant, google, remote, original.format).tag != after.tag) throw Stop(UNCERTAIN)
                if (!isCurrent()) throw Stop(UNCERTAIN)
                val now = System.currentTimeMillis()
                CloudRecordResult.Written(after.remote.copy(syncedAt = now, checkedAt = now, sizeBytes = revised.sizeBytes))
            } finally {
                snapshot.delete()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Stop) {
            CloudRecordResult.Failed(if (sent) UNCERTAIN else e.reason, mayHaveWritten = sent)
        } catch (_: Exception) {
            CloudRecordResult.Failed(if (sent) UNCERTAIN else "Could not verify the source. Check your connection and storage.",
                mayHaveWritten = sent)
        }
    }

    private suspend fun metadata(
        url: String, grant: AccessToken, google: Boolean, remote: RemoteOrigin, format: String,
    ): Version = request(url, grant) { connection ->
        checkStatus(connection.responseCode)
        val data = json(connection)
        val name = data[if (google) "title" else "name"] as? String ?: throw Stop(UNAVAILABLE)
        if (data["id"] != remote.itemId || !name.substringAfterLast('.', "").equals(format, true)) throw Stop(CONFLICT)
        if (google) {
            if ((data["labels"] as? Map<*, *>)?.get("trashed") == true ||
                (data["mimeType"] as? String)?.startsWith("application/vnd.google-apps.") != false) throw Stop(UNAVAILABLE)
            if ((data["capabilities"] as? Map<*, *>)?.get("canModifyContent") != true) throw Stop(ACCESS)
        } else if (data["deleted"] != null || data["folder"] != null || data["file"] !is Map<*, *>) throw Stop(UNAVAILABLE)
        val tag = data[if (google) "etag" else "eTag"] as? String ?: throw Stop(UNSAFE)
        if (tag.length !in 3..1024 || tag.first() != '"' || tag.last() != '"' ||
            tag.substring(1, tag.lastIndex).any { it == '"' || it.code !in 33..126 }) throw Stop(UNSAFE)
        val md5 = data["md5Checksum"] as? String
        val etag = if (google) md5?.let { "md5:$it" } ?: data["version"]?.let { "version:$it" } else tag
        val modified = data[if (google) "modifiedDate" else "lastModifiedDateTime"] as? String
        val size = if (google) (data["fileSize"] as? String)?.toLongOrNull() else (data["size"] as? Number)?.toLong()
        Version(tag, remote.copy(eTag = etag, cTag = if (google) md5 else data["cTag"] as? String,
            sizeBytes = size, lastModified = modified?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }),
            if (google) data["sha256Checksum"] as? String else null)
    }

    private suspend fun initiate(url: String, grant: AccessToken, tag: String, mime: String, size: Long): String =
        request(url, grant) { connection ->
            connection.requestMethod = "PUT"
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(0)
            connection.setRequestProperty("If-Match", tag)
            connection.setRequestProperty("X-Upload-Content-Type", mime)
            connection.setRequestProperty("X-Upload-Content-Length", size.toString())
            connection.outputStream.close()
            checkStatus(connection.responseCode)
            val session = URI(connection.getHeaderField("Location") ?: throw Stop(UNSAFE))
            if (session.scheme != "https" || session.rawAuthority != "www.googleapis.com" ||
                session.rawPath != URI(url).rawPath || session.rawFragment != null ||
                session.rawQuery.orEmpty().split('&').none { it.startsWith("upload_id=") && it.length > 10 }) throw Stop(UNSAFE)
            session.toASCIIString()
        }

    /** Use the importer's bounded storage recovery for both verification GETs. Never retry the PUT. */
    private suspend fun graphHash(itemId: String, grant: AccessToken, length: Long): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        val sink = object : OutputStream() {
            override fun write(value: Int) = write(byteArrayOf(value.toByte()), 0, 1)
            override fun write(bytes: ByteArray, offset: Int, len: Int) {
                if (len > length - count) throw Stop(UNSAFE)
                digest.update(bytes, offset, len)
                count += len
            }
        }
        val http = GraphHttp(connectTimeoutMs = 20_000, readTimeoutMs = 60_000, connectionFactory = connectionFactory)
        val result = http.download(itemId, grant, sink) {}
        currentCoroutineContext().ensureActive()
        when (result) {
            DownloadOutcome.Cancelled -> throw CancellationException()
            is DownloadOutcome.Failed -> throw Stop(when (result.failure) {
                RemoteFailure.AuthExpired, RemoteFailure.AuthRequired, RemoteFailure.PermissionDenied -> ACCESS
                RemoteFailure.NotFound -> UNAVAILABLE
                else -> "Could not verify the OneDrive download. Reopen the online workbook."
            })
            is DownloadOutcome.Completed -> if (result.bytesWritten != length || count != length) return null
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private suspend fun <T> request(url: String, grant: AccessToken?, block: suspend (HttpURLConnection) -> T): T {
        currentCoroutineContext().ensureActive()
        val endpoint = URL(url)
        if (endpoint.protocol != "https" || endpoint.userInfo != null || endpoint.port !in listOf(-1, 443) ||
            grant != null && endpoint.host !in listOf("www.googleapis.com", GraphUrls.API_HOST)) throw Stop(UNSAFE)
        val connection = connectionFactory(endpoint)
        return try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.setRequestProperty("Cache-Control", "no-cache")
            if (grant != null) connection.setRequestProperty("Authorization", "Bearer ${grant.reveal()}")
            block(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun checkStatus(code: Int) {
        when (code) {
            200, 201 -> Unit
            409, 412 -> throw Stop(CONFLICT)
            401, 403 -> throw Stop(ACCESS)
            404, 410 -> throw Stop(UNAVAILABLE)
            else -> throw Stop("The provider could not verify the workbook. Try again later.")
        }
    }

    private fun json(connection: HttpURLConnection): Map<*, *> {
        val body = ByteArrayOutputStream()
        connection.inputStream.use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val size = input.read(buffer)
                if (size < 0) break
                if (body.size() + size > 512 * 1024) throw Stop(UNSAFE)
                body.write(buffer, 0, size)
            }
        }
        return MiniJson.parse(body.toString("UTF-8")) as? Map<*, *> ?: throw Stop(UNSAFE)
    }
}

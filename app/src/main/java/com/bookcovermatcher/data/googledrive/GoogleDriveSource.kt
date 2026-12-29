// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data.googledrive

import com.bookcovermatcher.core.remote.*
import com.bookcovermatcher.core.wishlist.MiniJson
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.SocketTimeoutException
import java.time.Instant
import kotlinx.coroutines.*

/** Only the file ID returned by Picker can be probed or downloaded in this transfer. */
class GoogleDriveSource(
    private val fileId: String,
    private val connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) : RemoteFileSource {
    @Volatile var token: String? = null

    override suspend fun probe(itemId: String): RemoteResult<RemoteState> = withContext(Dispatchers.IO) {
        if (itemId != fileId || !GoogleDriveFiles.validId(fileId)) {
            return@withContext RemoteResult.Err(RemoteFailure.BadRequest)
        }
        try {
            val data = json("files/$fileId?fields=id,name,mimeType,size,modifiedTime,version,md5Checksum,trashed,capabilities(canDownload)&supportsAllDrives=true")
            val item = GoogleDriveFiles.item(data)
            if (data["id"] != fileId) RemoteResult.Err(RemoteFailure.UnexpectedResponse)
            else if (data["trashed"] == true) RemoteResult.Ok(RemoteState.Deleted)
            else if (item == null) RemoteResult.Err(RemoteFailure.InvalidWorkbook)
            else RemoteResult.Ok(RemoteState.Present(item))
        } catch (e: CancellationException) { throw e }
        catch (e: DriveFailure) { RemoteResult.Err(e.failure) }
        catch (e: SocketTimeoutException) { RemoteResult.Err(RemoteFailure.Timeout) }
        catch (e: java.io.IOException) { RemoteResult.Err(RemoteFailure.Unstable) }
        catch (e: Exception) { RemoteResult.Err(RemoteFailure.UnexpectedResponse) }
    }

    override suspend fun download(item: RemoteItem, sink: OutputStream, onProgress: (DownloadProgress) -> Unit): DownloadOutcome = withContext(Dispatchers.IO) {
        val checked = probe(item.id)
        if (checked is RemoteResult.Err) return@withContext DownloadOutcome.Failed(checked.failure)
        val current = ((checked as RemoteResult.Ok).value as? RemoteState.Present)?.item
        if (current == null || current.isFolder || !GoogleDriveFiles.allowedName(current.name)) {
            return@withContext DownloadOutcome.Failed(RemoteFailure.InvalidWorkbook)
        }
        // Never attach new bytes to the version or name captured by a previous Picker probe.
        if (current != item) return@withContext DownloadOutcome.Failed(RemoteFailure.UnexpectedResponse)
        try {
            val connection = connect("files/$fileId?alt=media&supportsAllDrives=true")
            val downloaded = try {
                checkStatus(connection)
                val total = connection.contentLengthLong.takeIf { it >= 0 }
                var written = 0L
                connection.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        sink.write(buffer, 0, count)
                        written += count
                        onProgress(DownloadProgress(written, total))
                    }
                }
                if ((total != null && total != written) || (item.sizeBytes != null && item.sizeBytes != written)) {
                    return@withContext DownloadOutcome.Failed(RemoteFailure.UnexpectedResponse)
                }
                written
            } finally { connection.disconnect() }
            // A writer can replace a workbook during the media request, even at the same size.
            when (val after = probe(item.id)) {
                is RemoteResult.Err -> DownloadOutcome.Failed(after.failure)
                is RemoteResult.Ok -> if ((after.value as? RemoteState.Present)?.item == item)
                    DownloadOutcome.Completed(downloaded)
                else DownloadOutcome.Failed(RemoteFailure.UnexpectedResponse)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: DriveFailure) { DownloadOutcome.Failed(e.failure) }
        catch (e: SocketTimeoutException) { DownloadOutcome.Failed(RemoteFailure.Timeout) }
        // Sink IO failures propagate to SafeWorkbookDownload, which distinguishes storage exhaustion.
    }

    private suspend fun connect(path: String): HttpURLConnection {
        val accessToken = token ?: throw DriveFailure(RemoteFailure.AuthRequired)
        return connectionFactory(URL("https://www.googleapis.com/drive/v3/$path")).apply {
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("Cache-Control", "no-cache")
            connectTimeout = 20_000
            readTimeout = 20_000
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
    }

    private fun checkStatus(connection: HttpURLConnection) {
        val code = connection.responseCode
        val failure = when (code) {
            200 -> null
            401 -> { token = null; RemoteFailure.AuthExpired }
            403 -> RemoteFailure.PermissionDenied
            404 -> RemoteFailure.NotFound
            429 -> RemoteFailure.Throttled(connection.getHeaderField("Retry-After")?.toLongOrNull())
            in 500..599 -> RemoteFailure.ServerError(code)
            else -> RemoteFailure.BadRequest
        }
        if (failure != null) throw DriveFailure(failure)
    }

    private suspend fun json(path: String): Map<*, *> {
        val connection = connect(path)
        try {
            checkStatus(connection)
            val bytes = connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (out.size() <= 2 * 1024 * 1024) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                }
                out.toByteArray()
            }
            if (bytes.size > 2 * 1024 * 1024) throw DriveFailure(RemoteFailure.UnexpectedResponse)
            return MiniJson.parse(bytes.toString(Charsets.UTF_8)) as? Map<*, *>
                ?: throw DriveFailure(RemoteFailure.UnexpectedResponse)
        } finally { connection.disconnect() }
    }

    private class DriveFailure(val failure: RemoteFailure) : Exception()
}

/** Google documents are deliberately excluded, even if their display name ends with .xlsx. */
object GoogleDriveFiles {
    const val FOLDER = "application/vnd.google-apps.folder"
    private val fileIdPattern = Regex("[A-Za-z0-9_-]{1,200}")
    fun validId(id: String) = fileIdPattern.matches(id)
    fun allowedName(name: String): Boolean = name.endsWith(".xlsx", true) || name.endsWith(".xlsm", true)

    fun item(data: Map<*, *>): RemoteItem? {
        val id = data["id"] as? String ?: return null
        val name = data["name"] as? String ?: return null
        val mime = data["mimeType"] as? String ?: return null
        val folder = mime == FOLDER
        if (!folder && (!allowedName(name) || mime.startsWith("application/vnd.google-apps."))) return null
        if (!folder && (data["capabilities"] as? Map<*, *>)?.get("canDownload") == false) return null
        if (data["trashed"] == true) return null
        return RemoteItem(id, name, folder,
            eTag = (data["md5Checksum"] as? String)?.let { "md5:$it" }
                ?: data["version"]?.toString()?.let { "version:$it" },
            cTag = data["md5Checksum"] as? String,
            sizeBytes = data["size"]?.toString()?.toLongOrNull(),
            lastModified = (data["modifiedTime"] as? String)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
        )
    }
}

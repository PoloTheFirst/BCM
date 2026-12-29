// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.online

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import java.util.UUID

/**
 * One user-initiated transfer. A random read-only URI refers only to the re-encoded
 * pixels in memory. An old URI can never return the next book. The descriptor must be
 * seekable for image readers which inspect the header before decoding the full JPEG.
 */
class CoverShareProvider : ContentProvider() {
    private val worker by lazy {
        val thread = HandlerThread("BCM cover reader").apply { start() }
        Handler(thread.looper)
    }

    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/jpeg"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val bytes = resolve(uri)
        val supported = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val columns = projection?.filter { it in supported }?.toTypedArray() ?: supported
        return MatrixCursor(columns).apply {
            val row = newRow()
            columns.forEach { row.add(if (it == OpenableColumns.SIZE) bytes.size.toLong() else "cover.jpg") }
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read only")
        val bytes = resolve(uri)
        return requireNotNull(context).getSystemService(StorageManager::class.java)
            .openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, object : ProxyFileDescriptorCallback() {
                override fun onRelease() = Unit
                override fun onGetSize() = bytes.size.toLong()
                override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                    if (offset !in 0L until bytes.size.toLong()) return 0
                    val start = offset.toInt()
                    val count = minOf(size, bytes.size - start, data.size)
                    bytes.copyInto(data, 0, start, start + count)
                    return count
                }
            }, worker)
    }

    companion object {
        private const val LIFETIME_MS = 5 * 60_000L
        private class Grant(val uri: Uri, val bytes: ByteArray, val expires: Long)
        @Volatile private var active: Grant? = null

        fun clear() { active = null }

        private fun resolve(uri: Uri): ByteArray = active
            ?.takeIf { it.uri == uri && SystemClock.elapsedRealtime() < it.expires }?.bytes
            ?: throw FileNotFoundException("Cover expired")

        internal fun shareIntent(context: Context, jpeg: ByteArray, google: Boolean): Intent {
            val uri = Uri.Builder().scheme("content").authority(context.packageName + ".cover")
                .appendPath(UUID.randomUUID().toString()).appendPath("cover.jpg").build()
            active = Grant(uri, jpeg, SystemClock.elapsedRealtime() + LIFETIME_MS)
            Handler(Looper.getMainLooper()).postDelayed({ if (active?.uri == uri) clear() }, LIFETIME_MS)
            return Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("Cover", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (google) setPackage("com.google.android.googlequicksearchbox")
            }
        }
    }
}

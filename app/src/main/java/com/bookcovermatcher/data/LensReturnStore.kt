// SPDX-License-Identifier: GPL-3.0-or-later
package com.bookcovermatcher.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.bookcovermatcher.core.secret.AesGcmSecretBox
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CancellationException

/** A single, private Lens round trip. Never open an external URI or retain a source URL, grant or token. */
internal class LensReturnStore(
    directory: File,
    private val boot: () -> Int,
    private val elapsed: () -> Long,
    private val key: (create: Boolean) -> SecretKey?,
) {
    constructor(context: Context) : this(
        context.cacheDir,
        { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) },
        SystemClock::elapsedRealtime,
        { create -> deviceKey(create) },
    )

    private val file = File(directory, "lens-return-v1")
    class Recovery(val jpeg: ByteArray, val workbook: SavedWorkbook?, val deadline: Long)

    /** The ID can be reused after removal. Bind the import and destination as well as the bytes. */
    private fun binding(entry: SavedWorkbook): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeUTF(entry.id)
            out.writeUTF(entry.sha256)
            out.writeLong(entry.sizeBytes)
            out.writeLong(entry.importedAt)
            out.writeUTF(entry.fileName)
            out.writeUTF(entry.origin.name)
            out.writeUTF(entry.local?.uri.orEmpty())
            out.writeBoolean(entry.local?.retained == true)
            out.writeUTF(entry.remote?.itemId.orEmpty())
            out.writeUTF(entry.remote?.accountKey.orEmpty())
        }
        return MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray())
    }

    fun hasPendingReturn(): Boolean = file.isFile

    fun clear() {
        file.delete()
    }

    /** File time is only a cleanup hint. The encrypted monotonic deadline decides eligibility. */
    fun prune() {
        if (file.exists() && System.currentTimeMillis() - file.lastModified() !in 0L until TTL_MS) clear()
    }

    fun save(jpeg: ByteArray, entry: SavedWorkbook?): Boolean {
        clear()
        if (jpeg.size !in 1..MAX_JPEG) return false
        val bootId = boot()
        if (bootId < 0) return false
        val bytes = ByteArrayOutputStream(jpeg.size + 160)
        DataOutputStream(bytes).use { out ->
            out.writeInt(bootId)
            out.writeLong(elapsed())
            out.writeBoolean(entry != null)
            if (entry != null) {
                out.writeUTF(entry.id)
                out.write(binding(entry))
            }
            out.writeInt(jpeg.size)
            out.write(jpeg)
        }
        val encrypted = AesGcmSecretBox.seal(key(true) ?: return false, bytes.toByteArray())
        // A partial write is unusable because the entire record is authenticated.
        file.outputStream().use { it.write(encrypted) }
        return true
    }

    /** Consume even a corrupt or expired handoff. A mismatched workbook invalidates the cover too. */
    suspend fun take(library: WorkbookLibrary): Recovery? {
        if (!file.isFile) return null
        try {
            if (file.length() !in 1L..(MAX_JPEG + 1024L)) return null
            val encrypted = file.readBytes()
            if (!file.delete()) return null
            val plain = AesGcmSecretBox.open(key(false) ?: return null, encrypted)
            DataInputStream(ByteArrayInputStream(plain)).use { input ->
                if (input.readInt() != boot()) return null
                val start = input.readLong()
                if (elapsed() - start !in 0L until TTL_MS) return null
                val workbook = if (input.readBoolean()) {
                    val entry = library.byId(input.readUTF()) ?: return null
                    val fingerprint = ByteArray(32).also { input.readFully(it) }
                    if (!binding(entry).contentEquals(fingerprint)) return null
                    val source = library.fileOf(entry)
                    if (!source.isFile || source.length() != entry.sizeBytes ||
                        WorkbookSourceStatus.documentHash(source.inputStream(), entry.sizeBytes) != entry.sha256) return null
                    val current = library.byId(entry.id) ?: return null
                    if (!binding(current).contentEquals(fingerprint)) return null
                    current
                } else null
                val length = input.readInt()
                if (length !in 1..MAX_JPEG || length != input.available()) return null
                return Recovery(ByteArray(length).also { input.readFully(it) }, workbook, start + TTL_MS)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        } finally {
            clear()
        }
    }

    companion object {
        const val TTL_MS = 20 * 60_000L
        private const val MAX_JPEG = 8 * 1024 * 1024
        private const val ALIAS = "bcm_lens_return_v1"

        private fun deviceKey(create: Boolean): SecretKey? {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
            if (!create) return null
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(AesGcmSecretBox.KEY_BITS)
                .build())
            return generator.generateKey()
        }
    }
}

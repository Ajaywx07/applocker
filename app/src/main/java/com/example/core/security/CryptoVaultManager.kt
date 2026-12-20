package com.example.core.security

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class BackupEntry(
    val title: String,
    val folder: String,
    val mimeType: String,
    val isVideo: Boolean,
    val bytes: ByteArray
)

/**
 * Hardware-backed Android Keystore AES-256-GCM authenticated encryption engine.
 *
 * Blob format:
 *   [1 byte keyVersion] [12 bytes random GCM IV] [ciphertext + 16 byte GCM auth tag]
 *
 * Supports images, videos (with in-memory MediaDataSource thumbnail/playback),
 * public MediaStore gallery restoration, and encrypted `.rvbackup` archives.
 */
class CryptoVaultManager(private val context: Context) {

    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }

    fun getOrCreateNamespaceDir(namespace: String): File {
        val safeNamespace = sanitizeNamespace(namespace)
        val dir = File(context.filesDir, safeNamespace)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun encryptAndStore(
        namespace: String,
        plainBytes: ByteArray,
        keyVersion: Int
    ): File {
        val dir = getOrCreateNamespaceDir(namespace)
        val outFile = File(dir, "${UUID.randomUUID()}.rvenc")
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val secretKey = getOrCreateSecretKey(keyVersion)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        require(iv.size == GCM_IV_LENGTH) { "Unexpected GCM IV length: ${iv.size}" }
        val cipherText = try {
            cipher.doFinal(plainBytes)
        } finally {
            plainBytes.fill(0)
        }
        FileOutputStream(outFile).use { fos ->
            fos.write(keyVersion.coerceIn(1, 255))
            fos.write(iv)
            fos.write(cipherText)
            fos.flush()
        }
        cipherText.fill(0)
        return outFile
    }

    fun decryptBytes(filePath: String, expectedNamespace: String): ByteArray {
        val file = File(filePath)
        val namespaceDir = getOrCreateNamespaceDir(expectedNamespace).canonicalFile
        val canonicalTarget = file.canonicalFile
        check(canonicalTarget.path.startsWith(namespaceDir.path + File.separator)) {
            "Namespace isolation violation blocked for $filePath"
        }
        val raw = file.readBytes()
        require(raw.size > 1 + GCM_IV_LENGTH + 16) { "Corrupted encrypted blob" }
        val keyVersion = raw[0].toInt() and 0xFF
        val iv = raw.copyOfRange(1, 1 + GCM_IV_LENGTH)
        val cipherBytes = raw.copyOfRange(1 + GCM_IV_LENGTH, raw.size)
        raw.fill(0)

        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(keyVersion), spec)
        return try {
            cipher.doFinal(cipherBytes)
        } finally {
            cipherBytes.fill(0)
            iv.fill(0)
        }
    }

    fun decryptMediaThumbnail(
        filePath: String,
        expectedNamespace: String,
        isVideo: Boolean,
        maxDimensionPx: Int = 720
    ): Bitmap? {
        val plain = decryptBytes(filePath, expectedNamespace)
        return try {
            if (isVideo) {
                extractVideoFrame(plain, maxDimensionPx)
            } else {
                decodeSampledBitmap(plain, maxDimensionPx)
            }
        } finally {
            plain.fill(0)
        }
    }

    fun createEncryptedBackupCopy(
        sourceFilePath: String,
        sourceNamespace: String,
        backupNamespace: String,
        keyVersion: Int
    ): File {
        val plain = decryptBytes(sourceFilePath, sourceNamespace)
        return encryptAndStore(backupNamespace, plain, keyVersion)
    }

    fun createBoundedThumbnailJpeg(
        filePath: String,
        expectedNamespace: String,
        isVideo: Boolean,
        maxDimensionPx: Int = 256,
        maxBytes: Int = 65_536
    ): ByteArray? {
        val bmp = decryptMediaThumbnail(filePath, expectedNamespace, isVideo, maxDimensionPx) ?: return null
        return try {
            var quality = 78
            var result: ByteArray
            do {
                val baos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                result = baos.toByteArray()
                quality -= 12
            } while (result.size > maxBytes && quality >= 24)
            if (result.size <= maxBytes) result else result.copyOf(maxBytes)
        } finally {
            bmp.recycle()
        }
    }

    private fun decodeSampledBitmap(plain: ByteArray, maxDimensionPx: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(plain, 0, plain.size, boundsOpts)
        val sampleSize = computeSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDimensionPx)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(plain, 0, plain.size, decodeOpts)
    }

    private fun extractVideoFrame(plainVideoBytes: ByteArray, maxDimensionPx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            val dataSource = InMemoryMediaDataSource(plainVideoBytes)
            retriever.setDataSource(dataSource)
            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return null
            if (frame.width <= maxDimensionPx && frame.height <= maxDimensionPx) {
                frame
            } else {
                val scale = maxDimensionPx.toFloat() / maxOf(frame.width, frame.height).toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    frame,
                    (frame.width * scale).toInt().coerceAtLeast(1),
                    (frame.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled != frame) frame.recycle()
                scaled
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Restores a decrypted photo or video back to the device's public gallery & Google Photos via MediaStore.
     */
    fun restoreToPublicGallery(
        plainBytes: ByteArray,
        displayName: String,
        mimeType: String,
        isVideo: Boolean
    ): Uri {
        val resolver = context.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (isVideo) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
        } else {
            if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val relativeFolder = if (isVideo) Environment.DIRECTORY_DCIM else Environment.DIRECTORY_DCIM
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$relativeFolder/CalcVault")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(collection, values)
            ?: error("Unable to create MediaStore gallery entry")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(plainBytes)
                out.flush()
            } ?: error("Unable to write to gallery stream")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            return uri
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        } finally {
            plainBytes.fill(0)
        }
    }

    /**
     * Packages all items in a namespace into a single AES-256-GCM encrypted `.rvbackup` stream.
     */
    fun writeEncryptedBackup(
        entries: List<BackupEntry>,
        keyVersion: Int,
        outputStream: OutputStream
    ) {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { dos ->
            dos.writeInt(BACKUP_MAGIC)
            dos.writeInt(entries.size)
            entries.forEach { entry ->
                dos.writeUTF(entry.title)
                dos.writeUTF(entry.folder)
                dos.writeUTF(entry.mimeType)
                dos.writeBoolean(entry.isVideo)
                dos.writeInt(entry.bytes.size)
                dos.write(entry.bytes)
                entry.bytes.fill(0)
            }
            dos.flush()
        }
        val plainArchive = baos.toByteArray()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey(keyVersion))
        val iv = cipher.iv
        val cipherText = try {
            cipher.doFinal(plainArchive)
        } finally {
            plainArchive.fill(0)
        }
        outputStream.use { out ->
            out.write(keyVersion.coerceIn(1, 255))
            out.write(iv)
            out.write(cipherText)
            out.flush()
        }
        cipherText.fill(0)
    }

    fun readEncryptedBackup(rawBackup: ByteArray): List<BackupEntry> {
        require(rawBackup.size > 1 + GCM_IV_LENGTH + 16) { "Invalid backup file" }
        val keyVersion = rawBackup[0].toInt() and 0xFF
        val iv = rawBackup.copyOfRange(1, 1 + GCM_IV_LENGTH)
        val cipherBytes = rawBackup.copyOfRange(1 + GCM_IV_LENGTH, rawBackup.size)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            getOrCreateSecretKey(keyVersion),
            GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        )
        val plainArchive = cipher.doFinal(cipherBytes)
        cipherBytes.fill(0)
        iv.fill(0)
        return try {
            DataInputStream(ByteArrayInputStream(plainArchive)).use { dis ->
                val magic = dis.readInt()
                require(magic == BACKUP_MAGIC) { "Unsupported backup format" }
                val count = dis.readInt().coerceIn(0, 5000)
                buildList(count) {
                    repeat(count) {
                        val title = dis.readUTF()
                        val folder = dis.readUTF()
                        val mime = dis.readUTF()
                        val isVideo = dis.readBoolean()
                        val len = dis.readInt()
                        val data = ByteArray(len)
                        dis.readFully(data)
                        add(BackupEntry(title, folder, mime, isVideo, data))
                    }
                }
            }
        } finally {
            plainArchive.fill(0)
        }
    }

    fun reEncryptFile(filePath: String, namespace: String, newKeyVersion: Int): File {
        val plain = decryptBytes(filePath, namespace)
        val newFile = encryptAndStore(namespace, plain, newKeyVersion)
        secureDelete(filePath)
        return newFile
    }

    fun secureDelete(filePath: String): Boolean {
        val file = File(filePath)
        if (!file.exists()) return false
        return try {
            val len = file.length()
            if (len in 1..(16L * 1024L * 1024L)) {
                FileOutputStream(file).use { fos ->
                    val zeros = ByteArray(4096)
                    var remaining = len
                    while (remaining > 0) {
                        val toWrite = minOf(remaining, zeros.size.toLong()).toInt()
                        fos.write(zeros, 0, toWrite)
                        remaining -= toWrite
                    }
                    fos.flush()
                }
            }
            file.delete()
        } catch (_: Exception) {
            file.delete()
        }
    }

    fun wipeNamespace(namespace: String) {
        val dir = getOrCreateNamespaceDir(namespace)
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                child.deleteRecursively()
            } else {
                secureDelete(child.absolutePath)
            }
        }
    }

    fun calculateNamespaceSizeBytes(namespace: String): Long {
        val dir = getOrCreateNamespaceDir(namespace)
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun listOrphanBlobs(namespace: String, referencedPaths: Set<String>): List<File> {
        val dir = getOrCreateNamespaceDir(namespace)
        return dir.listFiles()
            ?.filter { it.isFile && it.extension == "rvenc" && it.absolutePath !in referencedPaths }
            ?: emptyList()
    }

    private fun getOrCreateSecretKey(version: Int): SecretKey {
        val alias = "${KEY_ALIAS_PREFIX}_v$version"
        val existing = keyStore.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun sanitizeNamespace(namespace: String): String {
        val segments = namespace.split("/").filter { it.isNotBlank() && it != ".." && it != "." }
        require(segments.isNotEmpty()) { "Invalid namespace" }
        return segments.joinToString("/") { it.replace(Regex("[^a-zA-Z0-9_\\-]"), "_") }
    }

    private fun computeSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val largest = maxOf(width, height)
        while (largest / sample > maxDim) {
            sample *= 2
        }
        return sample
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS_PREFIX = "rubivault_aes_key"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH = 12
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val BACKUP_MAGIC = 0x5256424B // "RVBK"
    }
}

/**
 * In-memory MediaDataSource so decrypted video frames/playback never touch unencrypted disk storage.
 */
class InMemoryMediaDataSource(private val bytes: ByteArray) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= bytes.size) return -1
        val remaining = (bytes.size - position).toInt()
        val count = minOf(size, remaining)
        System.arraycopy(bytes, position.toInt(), buffer, offset, count)
        return count
    }

    override fun getSize(): Long = bytes.size.toLong()

    override fun close() {
        // Caller manages zeroization lifecycle
    }
}

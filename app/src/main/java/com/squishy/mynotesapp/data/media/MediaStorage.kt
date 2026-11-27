package com.squishy.mynotesapp.data.media

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.squishy.mynotesapp.data.security.CryptoManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the files that back image and voice notes. Everything lives in the app's
 * private files dir so notes keep working after the original picker URI expires.
 *
 * Encrypted files keep their original name with an extra `.enc` suffix
 * (e.g. `abc.jpg.enc`) so they can be decrypted back to the right type.
 */
@Singleton
class MediaStorage @Inject constructor(
    @ApplicationContext private val context: Context,
    private val crypto: CryptoManager,
) {
    private val imagesDir get() = File(context.filesDir, "images").apply { mkdirs() }
    private val audioDir get() = File(context.filesDir, "audio").apply { mkdirs() }

    /**
     * Copies a picked image into app storage and returns its absolute path.
     * When [encrypt] is true the plaintext never touches disk.
     */
    suspend fun importImage(source: Uri, encrypt: Boolean): String = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(source).use { input ->
            requireNotNull(input) { "Unable to open $source" }.readBytes()
        }
        val target = File(imagesDir, "${UUID.randomUUID()}.jpg")
        if (encrypt) {
            val encrypted = File(target.path + ENC)
            crypto.encryptToFile(bytes, encrypted)
            encrypted.absolutePath
        } else {
            target.writeBytes(bytes)
            target.absolutePath
        }
    }

    /** A new empty file plus a content URI the camera app can write into. */
    fun newCameraTarget(): Pair<File, Uri> {
        val file = File(imagesDir, "${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return file to uri
    }

    fun newAudioFile(): File = File(audioDir, "${UUID.randomUUID()}.m4a")

    /** Encrypts a plaintext file, optionally deletes the original, and returns the new path. */
    suspend fun encryptFile(path: String, deleteSource: Boolean = true): String = withContext(Dispatchers.IO) {
        val source = File(path)
        val target = File(path + ENC)
        crypto.encryptToFile(source.readBytes(), target)
        if (deleteSource) source.delete()
        target.absolutePath
    }

    /** Decrypts an `.enc` file back to plaintext, optionally deletes the encrypted copy, and returns the new path. */
    suspend fun decryptFile(path: String, deleteSource: Boolean = true): String = withContext(Dispatchers.IO) {
        val source = File(path)
        val target = File(path.removeSuffix(ENC))
        target.writeBytes(crypto.decryptFile(source))
        if (deleteSource) source.delete()
        target.absolutePath
    }

    /** Decrypted contents of an encrypted file, kept in memory only. */
    suspend fun readDecrypted(path: String): ByteArray = withContext(Dispatchers.IO) {
        crypto.decryptFile(File(path))
    }

    suspend fun delete(path: String?) = withContext(Dispatchers.IO) {
        if (path != null) File(path).delete()
    }

    private companion object {
        const val ENC = ".enc"
    }
}

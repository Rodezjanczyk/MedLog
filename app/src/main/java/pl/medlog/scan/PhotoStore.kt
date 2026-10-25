package pl.medlog.scan

import android.content.Context
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest

/**
 * Photos live as content-addressed JPEG files under filesDir/photos/<sha256>.jpg.
 * The hash is what gets stored in event payloads; the file path is derived from it,
 * so there is no separate photos table to keep in sync.
 */
class PhotoStore(private val context: Context) {

    private val dir: File get() = File(context.filesDir, "photos").apply { mkdirs() }

    fun fileFor(hash: String): File = File(dir, "$hash.jpg")

    fun exists(hash: String): Boolean = fileFor(hash).exists()

    /** Saves JPEG bytes, returns the sha256 hash (also the file name). */
    fun save(jpeg: ByteArray): String {
        val hash = sha256Hex(jpeg)
        val f = fileFor(hash)
        if (!f.exists()) f.writeBytes(jpeg)
        return hash
    }

    fun save(bitmap: Bitmap, quality: Int = 85): String {
        val stream = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
        return save(stream.toByteArray())
    }

    fun uriFor(hash: String) = FileProvider.getUriForFile(
        context, "${context.packageName}.fileprovider", fileFor(hash),
    )

    fun delete(hash: String) {
        fileFor(hash).delete()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}

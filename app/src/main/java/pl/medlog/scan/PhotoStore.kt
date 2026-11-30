package pl.medlog.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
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

    /** Hashes of all stored photos. */
    fun allHashes(): Set<String> =
        dir.listFiles().orEmpty().mapNotNull { f -> f.name.removeSuffix(".jpg").takeIf { f.name.endsWith(".jpg") } }.toSet()

    /** Adds an already-verified photo file (backup import) under its hash, unless present. */
    fun importFile(hash: String, source: File) {
        val target = fileFor(hash)
        if (!target.exists()) writeAtomically(target) { tmp -> source.copyTo(tmp, overwrite = true) }
    }

    /** Write to a temp file, then rename: a crash never leaves a truncated photo under its hash. */
    private fun writeAtomically(target: File, write: (File) -> Unit) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        try {
            write(tmp)
            if (!tmp.renameTo(target)) throw java.io.IOException("rename failed: ${target.name}")
        } finally {
            tmp.delete()
        }
    }

    /**
     * Saves an image file's bytes (e.g. picked from the gallery), returns the sha256 hash (also
     * the file name). Images larger than [PhotoSizing.MAX_EDGE] are re-encoded smaller, with the
     * EXIF rotation applied (the re-encoded JPEG carries no EXIF). Blocking — call off main.
     */
    fun save(image: ByteArray): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, bounds)
        if (bounds.outWidth <= 0 || maxOf(bounds.outWidth, bounds.outHeight) <= PhotoSizing.MAX_EDGE) {
            return saveBytes(image)
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = PhotoSizing.sampleSize(bounds.outWidth, bounds.outHeight)
        }
        val decoded = BitmapFactory.decodeByteArray(image, 0, image.size, opts) ?: return saveBytes(image)
        val degrees = runCatching {
            when (ExifInterface(image.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        val upright = if (degrees == 0f) decoded else Bitmap.createBitmap(
            decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(degrees) }, true,
        )
        return save(upright)
    }

    /** Saves a bitmap (e.g. a camera capture) as JPEG, downscaled to [PhotoSizing.MAX_EDGE]. */
    fun save(bitmap: Bitmap, quality: Int = 85): String {
        val (w, h) = PhotoSizing.target(bitmap.width, bitmap.height)
        val scaled = if (w == bitmap.width && h == bitmap.height) bitmap
            else Bitmap.createScaledBitmap(bitmap, w, h, true)
        val stream = java.io.ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, stream)
        return saveBytes(stream.toByteArray())
    }

    private fun saveBytes(bytes: ByteArray): String {
        val hash = sha256Hex(bytes)
        val f = fileFor(hash)
        if (!f.exists()) writeAtomically(f) { tmp -> tmp.writeBytes(bytes) }
        return hash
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

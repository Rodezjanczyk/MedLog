package pl.medlog.report

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.print.PrintAttributes
import android.print.pdf.PrintedPdfDocument
import androidx.core.content.FileProvider
import pl.medlog.scan.PhotoStore
import java.io.File
import java.time.ZoneId

/**
 * Stage 3: renders a [WarrantyClaim] to an A4 PDF and shares it together with the photos.
 * Everything that decides *what* goes on the page lives in [ReportContent] / [PdfLayout];
 * this file only draws [DrawOp]s and moves files around.
 */
class WarrantyPdf(private val context: Context, private val photoStore: PhotoStore) {

    data class Export(val pdf: File, val photos: List<File>, val text: String)

    /** Blocking (decodes photos) — call off the main thread. */
    fun export(claim: WarrantyClaim, zone: ZoneId = ZoneId.systemDefault()): Export {
        val content = ReportContent.from(claim, zone)
        val dir = File(context.cacheDir, "reports/claim").apply {
            deleteRecursively()
            mkdirs()
        }

        val photos = content.attachments.mapNotNull { a ->
            val src = photoStore.fileFor(a.photo.hash)
            if (src.exists()) src.copyTo(File(dir, a.fileName), overwrite = true) else null
        }

        val attrs = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .setResolution(PrintAttributes.Resolution("pdf", "pdf", 300, 300))
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()
        val doc = PrintedPdfDocument(context, attrs)
        val pdf = File(dir, ReportContent.pdfFileName(claim, zone))
        try {
            val paints = TextStyle.entries.associateWith(::paintFor)
            val measurer = TextMeasurer { s, style -> paints.getValue(style).measureText(s) }
            val pages = PdfLayout(doc.pageWidth.toFloat(), doc.pageHeight.toFloat(), measurer).layout(content)
            pages.forEachIndexed { i, ops ->
                val page = doc.startPage(i)
                ops.forEach { draw(page.canvas, it, paints) }
                doc.finishPage(page)
            }
            pdf.outputStream().use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
        return Export(pdf, photos, content.toPlainText())
    }

    /** One share sheet: the PDF, the original photos, and the text version as the message body. */
    fun share(export: Export, subject: String) {
        val uris = ArrayList<Uri>((listOf(export.pdf) + export.photos).map {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
        })
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = if (export.photos.isEmpty()) "application/pdf" else "*/*"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, export.text)
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            // Grant read access to every attachment, not only the first.
            clipData = ClipData.newRawUri(null, uris.first()).also { clip ->
                uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Wyślij zgłoszenie (PDF + zdjęcia)").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    private fun draw(canvas: Canvas, op: DrawOp, paints: Map<TextStyle, Paint>) {
        when (op) {
            is DrawOp.Text -> canvas.drawText(op.text, op.x, op.baseline, paints.getValue(op.style))
            is DrawOp.Rule -> canvas.drawLine(op.x1, op.y, op.x2, op.y, rulePaint)
            is DrawOp.Photo -> drawPhoto(canvas, op)
        }
    }

    private fun drawPhoto(canvas: Canvas, op: DrawOp.Photo) {
        val box = RectF(op.left, op.top, op.left + op.width, op.top + op.height)
        val bitmap = loadScaled(photoStore.fileFor(op.hash), maxSide = (maxOf(op.width, op.height) * PX_PER_PT).toInt())
        if (bitmap == null) {
            canvas.drawRect(box, rulePaint)
            canvas.drawText("(brak pliku zdjęcia)", box.left + 8f, box.centerY(), paintFor(TextStyle.CAPTION))
            return
        }
        val scale = minOf(box.width() / bitmap.width, box.height() / bitmap.height)
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        val dst = RectF(box.left, box.top, box.left + w, box.top + h)
        canvas.drawBitmap(bitmap, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.drawRect(dst, rulePaint)
        bitmap.recycle()
    }

    /** Decodes at roughly [maxSide] px (not the full 12 MP) and applies EXIF rotation. */
    private fun loadScaled(file: File, maxSide: Int): Bitmap? {
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val decoded = runCatching {
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull() ?: return null

        val degrees = runCatching {
            when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (degrees == 0f) return decoded
        val rotated = Bitmap.createBitmap(
            decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(degrees) }, true,
        )
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    private fun paintFor(style: TextStyle) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = style.size
        typeface = if (style.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        color = when (style) {
            TextStyle.SUBTITLE, TextStyle.CAPTION, TextStyle.FOOTER -> Color.DKGRAY
            else -> Color.BLACK
        }
    }

    private val rulePaint = Paint().apply {
        color = Color.GRAY
        strokeWidth = 0.5f
        style = Paint.Style.STROKE
    }

    private companion object {
        /** ~150 dpi for the photos: sharp enough to read a LOT, keeps the PDF small. */
        const val PX_PER_PT = 150f / 72f
    }
}

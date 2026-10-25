package pl.medlog.report

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import pl.medlog.data.model.Placement
import pl.medlog.data.model.TimelineEntry
import pl.medlog.data.settings.MedlogSettings
import java.io.File
import java.time.Instant
import java.time.ZoneId

/**
 * The plain-text complaint log — the "paste into an e-mail" variant. Built from the same
 * [ReportContent] as the PDF ([WarrantyPdf]), so both always say the same thing.
 */
object WarrantyReport {

    fun buildText(
        placement: Placement,
        timeline: List<TimelineEntry>,
        settings: MedlogSettings,
        photos: List<ReportPhoto> = emptyList(),
        now: Instant = Instant.now(),
    ): String = ReportContent.from(
        WarrantyClaim.build(placement, timeline, settings, photos, now),
        ZoneId.systemDefault(),
    ).toPlainText()

    fun share(context: Context, text: String, subject: String) {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, "reklamacja.txt").apply { writeText(text) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Wyślij zgłoszenie").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }
}

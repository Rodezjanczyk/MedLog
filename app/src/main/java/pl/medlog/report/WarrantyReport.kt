package pl.medlog.report

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import pl.medlog.data.model.Outcome
import pl.medlog.data.model.Placement
import pl.medlog.data.model.TimelineEntry
import pl.medlog.data.settings.MedlogSettings
import pl.medlog.ui.format.formatDateTime
import pl.medlog.ui.format.humanCoarse
import java.io.File
import java.time.Duration

/**
 * Stage 1: a plain-text complaint log for Medtronic. Stage 3 upgrades this to a PDF
 * and attaches the box / error-screen photos.
 */
object WarrantyReport {

    fun buildText(
        placement: Placement,
        timeline: List<TimelineEntry>,
        settings: MedlogSettings,
    ): String = buildString {
        val end = timeline.firstOrNull {
            it.outcome == Outcome.FAILED || it.outcome == Outcome.DISLODGED
        }?.at ?: placement.removedAt
        val worn = Duration.between(placement.appliedAt, end ?: placement.appliedAt)

        appendLine("ZGŁOSZENIE REKLAMACYJNE")
        appendLine("=".repeat(32))
        if (settings.patientName.isNotBlank()) appendLine("Pacjent: ${settings.patientName}")
        appendLine("Pompa: ${settings.pumpModel}" + settings.pumpSerial.takeIf { it.isNotBlank() }
            ?.let { ", SN $it" }.orEmpty())
        appendLine()
        appendLine("Produkt: ${placement.model}")
        placement.refNumber?.let { appendLine("REF: $it") }
        placement.lot?.let { appendLine("LOT: $it") }
        placement.serialNumber?.let { appendLine("SN: $it") }
        placement.expiryDate?.let { appendLine("Data ważności: $it") }
        appendLine()
        appendLine("Miejsce na ciele: ${placement.site.plLabel}")
        appendLine("Założono: ${placement.appliedAt.formatDateTime()}")
        end?.let { appendLine("Zdjęto / awaria: ${it.formatDateTime()}") }
        appendLine("Czas noszenia do zdarzenia: ${worn.humanCoarse()} (z deklarowanych ${placement.wearHours / 24} dni)")
        appendLine()

        val failure = timeline.firstOrNull { it.outcome == Outcome.FAILED }
        if (failure != null) {
            failure.symptom?.let { appendLine("Objaw: $it") }
            failure.deviceMessage?.let { appendLine("Komunikat urządzenia: $it") }
            failure.note?.let { appendLine("Uwagi: $it") }
        }

        val notes = timeline.filter { it.note != null && it.outcome == null }
        if (notes.isNotEmpty()) {
            appendLine()
            appendLine("Przebieg:")
            notes.forEach { appendLine("  ${it.at.formatDateTime()} — ${it.note}") }
        }

        appendLine()
        appendLine("Wygenerowano w MedLog.")
    }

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

package pl.medlog.report

import pl.medlog.data.model.Category
import pl.medlog.data.model.Outcome
import java.text.Normalizer
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The claim as labelled rows, ready to render. Text and PDF share this, so the two
 * versions can never disagree. Dates are absolute ("2026-09-05 08:20"), not "3 h temu":
 * the document is read days later by someone else.
 */
data class ReportContent(
    val title: String,
    val subtitle: String,
    val sections: List<Section>,
    val attachments: List<Attachment>,
    val footer: String,
) {
    data class Section(val heading: String, val rows: List<Row>)

    /** [label] null = free-standing line (e.g. a timeline entry). */
    data class Row(val label: String?, val value: String)

    data class Attachment(val photo: ReportPhoto, val fileName: String, val caption: String)

    fun toPlainText(): String = buildString {
        appendLine(title)
        appendLine("=".repeat(title.length))
        appendLine(subtitle)
        for (s in sections) {
            appendLine()
            appendLine(s.heading.uppercase(PL))
            for (r in s.rows) appendLine(if (r.label != null) "${r.label}: ${r.value}" else "  ${r.value}")
        }
        if (attachments.isNotEmpty()) {
            appendLine()
            appendLine(ATTACHMENTS_HEADING.uppercase(PL))
            attachments.forEach { appendLine("${it.fileName} — ${it.caption}") }
        }
        appendLine()
        appendLine(footer)
    }

    companion object {
        const val TITLE = "ZGŁOSZENIE REKLAMACYJNE"
        const val ATTACHMENTS_HEADING = "Załączniki — zdjęcia"
        private val PL = java.util.Locale.forLanguageTag("pl-PL")

        fun from(claim: WarrantyClaim, zone: ZoneId): ReportContent {
            val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(zone)
            fun Instant.f() = fmt.format(this)

            val patient = Section("Pacjent i pompa", listOfNotNull(
                claim.patientName?.let { Row("Pacjent", it) },
                Row("Pompa", claim.pumpModel ?: MISSING),
                Row("SN pompy", claim.pumpSerial ?: MISSING),
            ))

            val product = Section("Produkt", listOfNotNull(
                Row("Rodzaj", if (claim.category == Category.CGM_SENSOR) "Sensor CGM" else claim.category.plLabel),
                Row("Model", listOfNotNull(claim.manufacturer, claim.model).joinToString(" ")),
                Row("REF", claim.refNumber ?: MISSING),
                Row("LOT", claim.lot ?: MISSING),
                claim.serialNumber?.let { Row("SN", it) },
                Row("Data ważności", claim.expiryDate ?: MISSING),
            ))

            val declared = formatDeclared(claim.declaredWearHours)
            val percent = if (claim.declaredWearHours > 0)
                claim.worn.toMinutes() * 100 / (claim.declaredWearHours * 60L) else null
            val wornValue = "${formatDuration(claim.worn)} z deklarowanych $declared" +
                (percent?.let { " ($it%)" } ?: "")
            val (endLabel, wornLabel) = when (claim.endOutcome) {
                Outcome.FAILED -> "Awaria" to "Czas noszenia do awarii"
                Outcome.DISLODGED -> "Wypadło / odkleiło się" to "Czas noszenia do odklejenia"
                Outcome.SCHEDULED, Outcome.REACTION -> "Zdjęto" to "Czas noszenia"
                null -> null to "Czas noszenia (do chwili zgłoszenia, nadal założone)"
            }
            val usage = Section("Użycie", listOfNotNull(
                Row("Założono", claim.appliedAt.f()),
                Row("Miejsce założenia", claim.site.plLabel),
                endLabel?.let { label -> claim.endAt?.let { Row(label, it.f()) } },
                Row(wornLabel, wornValue),
                claim.shortfall?.let { Row("Krócej niż deklarowano o", formatDuration(it)) },
                claim.appliedNote?.let { Row("Uwagi przy założeniu", it) },
            ))

            val failureRows = buildList {
                if (claim.endOutcome == Outcome.FAILED) {
                    add(Row("Objaw", claim.symptom ?: MISSING))
                    add(Row("Komunikat urządzenia", claim.deviceMessage ?: MISSING))
                }
                claim.failureNote?.let { add(Row("Uwagi", it)) }
            }
            val failure = Section(
                if (claim.endOutcome == Outcome.FAILED) "Opis awarii" else "Opis zdarzenia",
                failureRows,
            )

            val progress = Section("Przebieg", claim.progress.map { Row(null, "${it.at.f()} — ${it.text}") })

            val attachments = claim.photos.mapIndexed { i, photo ->
                val n = i + 1
                Attachment(
                    photo = photo,
                    fileName = "%02d-%s.jpg".format(n, slug(photo.kind.plLabel)),
                    caption = "Zdjęcie $n: ${photo.kind.plLabel}" + (photo.addedAt?.let { ", dodane ${it.f()}" } ?: ""),
                )
            }

            return ReportContent(
                title = TITLE,
                subtitle = "Wygenerowano: ${claim.generatedAt.f()}",
                sections = listOf(patient, product, usage, failure, progress).filter { it.rows.isNotEmpty() },
                attachments = attachments,
                footer = "Dokument wygenerowany w aplikacji MedLog (osobisty dziennik pacjenta).",
            )
        }

        /** "reklamacja-guardian-4-sensor-hg9pqll-2026-09-07.pdf" */
        fun pdfFileName(claim: WarrantyClaim, zone: ZoneId): String {
            val day = DateTimeFormatter.ISO_LOCAL_DATE.withZone(zone).format(claim.endAt ?: claim.generatedAt)
            return listOfNotNull("reklamacja", slug(claim.model), claim.lot?.let(::slug), day)
                .filter { it.isNotEmpty() }
                .joinToString("-") + ".pdf"
        }

        private const val MISSING = "—"
    }
}

/** "2 dni 5 h 50 min", "1 dzień", "45 min". Exact to the minute — it goes into a complaint. */
fun formatDuration(d: Duration): String {
    val total = d.toMinutes().coerceAtLeast(0)
    val days = total / (60 * 24)
    val hours = (total % (60 * 24)) / 60
    val mins = total % 60
    return listOfNotNull(
        days.takeIf { it > 0 }?.let { "$it ${if (it == 1L) "dzień" else "dni"}" },
        hours.takeIf { it > 0 }?.let { "$it h" },
        mins.takeIf { it > 0 || total == 0L }?.let { "$it min" },
    ).joinToString(" ")
}

/** 168 → "7 dni", 72 → "3 dni", 36 → "36 h". */
fun formatDeclared(hours: Int): String = when {
    hours > 0 && hours % 24 == 0 -> (hours / 24).let { "$it ${if (it == 1) "dzień" else "dni"}" }
    else -> "$hours h"
}

/** ASCII file-name slug: "Ekran błędu" → "ekran-bledu". */
fun slug(s: String): String =
    Normalizer.normalize(s.replace('ł', 'l').replace('Ł', 'L'), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')

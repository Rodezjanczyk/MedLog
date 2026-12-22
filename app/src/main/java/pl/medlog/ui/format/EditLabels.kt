package pl.medlog.ui.format

import pl.medlog.data.core.EditDiff
import pl.medlog.data.model.BodySite
import java.time.Instant

/** "Miejsce: Ramię — lewe → Ramię — prawe", one line per corrected field. */
fun EditDiff.Change.plLabel(): String {
    val name = when (field) {
        "model" -> "Produkt"
        "site" -> "Miejsce"
        "appliedAt" -> "Założono"
        "removedAt" -> "Zdjęto"
        "lot" -> "LOT"
        "serialNumber" -> "SN"
        "expiryDate" -> "Ważność"
        "wearHours" -> "Czas noszenia"
        "note" -> "Notatka"
        else -> field
    }
    return "$name: ${text(from)} → ${text(to)}"
}

private fun EditDiff.Change.text(value: String?): String {
    if (value.isNullOrBlank()) return "brak"
    return when (field) {
        "site" -> BodySite.parse(value).plLabel
        "appliedAt", "removedAt" -> value.toLongOrNull()?.let { Instant.ofEpochMilli(it).formatDateTime() } ?: value
        "wearHours" -> value.toIntOrNull()?.let { "${it / 24} dni" } ?: value
        else -> value
    }
}

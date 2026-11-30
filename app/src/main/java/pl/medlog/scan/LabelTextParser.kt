package pl.medlog.scan

import java.time.LocalDate

/**
 * Best-effort extraction of label fields from OCR text — the fallback when there is
 * no usable barcode. Whatever it can't find stays null and the user fills it in.
 */
object LabelTextParser {

    data class Result(
        val refNumber: String? = null,
        val lot: String? = null,
        val serial: String? = null,
        val gtin: String? = null,
        val expiryDate: String? = null,
        val productionDate: String? = null,
        val modelGuess: String? = null,
    )

    private val ref = Regex("""REF\s*[:\-]?\s*([A-Z]{2,4}-?\s?\d{3,4}[A-Z]?)""", RegexOption.IGNORE_CASE)
    private val refLoose = Regex("""\b(MMT-?\s?\d{3,4}[A-Z]?)\b""", RegexOption.IGNORE_CASE)
    private val lot = Regex("""\bLOT\s*[:\-]?\s*([A-Z0-9]{4,15})""", RegexOption.IGNORE_CASE)
    private val sn = Regex("""\bSN\s*[:\-]?\s*([A-Z0-9]{4,20})""", RegexOption.IGNORE_CASE)
    // "(01) 00763000523794" (Guardian) or "GTIN 05705244017573" (Quick-set).
    private val gtin = Regex("""(?:GTIN|\(?01\)?)\s*[:\-]?\s*(\d{14})""", RegexOption.IGNORE_CASE)
    private val date = Regex("""\b(20\d{2})[-./](\d{1,2})[-./](\d{1,2})\b""")
    // First hit wins, so the more specific names come first (an Extended reservoir label says both).
    private val models = listOf(
        "Extended Reservoir" to "Zbiornik Extended 3,0 ml",
        "Reservoir" to "Zbiornik MiniMed 3,0 ml",
        "Zbiornik" to "Zbiornik MiniMed 3,0 ml",
        "Simplera" to "Simplera Sync",
        "Instinct" to "Instinct",
        "Guardian" to "Guardian 4 Sensor",
        "Silhouette" to "MiniMed Silhouette",
        "Sure-T" to "MiniMed Sure-T",
        "Sure T" to "MiniMed Sure-T",
        "Mio Advance" to "MiniMed Mio Advance",
        "Extended" to "MiniMed Extended",
        "Quick-set" to "MiniMed Quick-set",
        "Quick set" to "MiniMed Quick-set",
    )

    fun parse(text: String): Result {
        val flat = text.replace('\n', ' ')

        val dates = date.findAll(flat).mapNotNull { m ->
            runCatching {
                LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            }.getOrNull()
        }.sorted().toList()

        val refValue = (ref.find(flat)?.groupValues?.get(1) ?: refLoose.find(flat)?.groupValues?.get(1))
            ?.uppercase()?.replace(" ", "")?.let { if (it.startsWith("MMT") && !it.startsWith("MMT-")) it.replaceFirst("MMT", "MMT-") else it }

        return Result(
            refNumber = refValue,
            lot = lot.find(flat)?.groupValues?.get(1)?.uppercase(),
            serial = sn.find(flat)?.groupValues?.get(1)?.uppercase(),
            gtin = gtin.find(flat)?.groupValues?.get(1),
            expiryDate = dates.lastOrNull()?.toString(),
            productionDate = if (dates.size >= 2) dates.first().toString() else null,
            modelGuess = models.firstOrNull { flat.contains(it.first, ignoreCase = true) }?.second,
        )
    }
}

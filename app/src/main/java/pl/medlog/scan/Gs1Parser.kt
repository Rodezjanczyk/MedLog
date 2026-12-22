package pl.medlog.scan

import java.time.LocalDate
import java.time.YearMonth

/**
 * Minimal GS1 element-string parser for medical device labels (Medtronic sets/sensors).
 * Handles the AIs that appear on those boxes; ignores the rest.
 *
 * Input is what ML Kit returns for a GS1 DataMatrix / GS1-128: AIs concatenated,
 * variable-length fields terminated by GS (ASCII 29), optionally prefixed by a
 * symbology identifier and/or FNC1.
 */
object Gs1Parser {

    // FNC1 / group separator (ASCII 29). Keep it as an escape — never paste the raw control char.
    private const val GS = '\u001D'

    /** AI -> fixed length of the data part, for the fixed-length AIs we care about. */
    private val fixedLen = mapOf(
        "00" to 18, "01" to 14, "02" to 14,
        "11" to 6, "12" to 6, "13" to 6, "15" to 6, "16" to 6, "17" to 6,
        "20" to 2,
    )

    data class Result(
        val gtin: String? = null,
        val lot: String? = null,
        val serial: String? = null,
        val expiryDate: String? = null,     // ISO yyyy-MM-dd
        val productionDate: String? = null, // ISO yyyy-MM-dd
        val raw: String = "",
        val fields: Map<String, String> = emptyMap(),
    ) {
        val isEmpty get() = gtin == null && lot == null && serial == null &&
            expiryDate == null && productionDate == null
    }

    fun parse(rawValue: String): Result {
        val s = normalize(rawValue)
        if (s.isEmpty()) return Result(raw = rawValue)

        val fields = LinkedHashMap<String, String>()
        var i = 0
        while (i < s.length) {
            if (s[i] == GS) { i++; continue }
            val ai = readAi(s, i) ?: break
            i += ai.length
            val len = fixedLength(ai)
            val value: String
            if (len != null) {
                if (i + len > s.length) break
                value = s.substring(i, i + len)
                i += len
            } else {
                val gsIdx = s.indexOf(GS, i)
                val end = if (gsIdx == -1) s.length else gsIdx
                value = s.substring(i, end)
                i = end
            }
            fields[ai] = value
        }

        return Result(
            gtin = fields["01"] ?: fields["02"],
            lot = fields["10"],
            serial = fields["21"],
            expiryDate = fields["17"]?.let(::yymmddToIso),
            productionDate = (fields["11"] ?: fields["16"])?.let(::yymmddToIso),
            raw = rawValue,
            fields = fields,
        )
    }

    private fun normalize(v: String): String {
        var s = v
        for (id in listOf("]d2", "]C1", "]e0", "]d1", "]Q3")) {
            if (s.startsWith(id)) s = s.substring(id.length)
        }
        return s.trimStart(GS)
    }

    /**
     * Fixed data length, or null for variable-length fields (they end at GS). Measures (31xx-36xx)
     * and locations (41x) are fixed in GS1 too, so no GS has to follow them.
     */
    private fun fixedLength(ai: String): Int? = when {
        ai.length == 4 -> 6
        ai.startsWith("41") -> 13
        else -> fixedLen[ai]
    }

    /** AIs are 2 digits, 3 in the known 3-digit families, 4 for measures (31xx-36xx). */
    private fun readAi(s: String, at: Int): String? {
        if (at + 2 > s.length) return null
        val two = s.substring(at, at + 2)
        val twoInt = two.toIntOrNull() ?: return null
        if (twoInt in 31..36) {
            return if (at + 4 <= s.length) s.substring(at, at + 4) else null
        }
        val threeDigitFamily = twoInt in intArrayOf(24, 25, 39, 40, 41, 42, 43).toList()
        return if (threeDigitFamily && at + 3 <= s.length) s.substring(at, at + 3) else two
    }

    private fun yymmddToIso(yymmdd: String): String? {
        if (yymmdd.length != 6 || yymmdd.any { !it.isDigit() }) return null
        val year = 2000 + yymmdd.substring(0, 2).toInt()
        val month = yymmdd.substring(2, 4).toInt()
        val day = yymmdd.substring(4, 6).toInt()
        if (month !in 1..12) return null
        return try {
            val d = if (day == 0) YearMonth.of(year, month).atEndOfMonth()
            else LocalDate.of(year, month, day)
            d.toString()
        } catch (e: Exception) {
            null
        }
    }
}

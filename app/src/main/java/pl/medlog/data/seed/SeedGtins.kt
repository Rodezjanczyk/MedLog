package pl.medlog.data.seed

/**
 * Known GTIN (barcode AI 01) -> profile id. Seeded with what we have confirmed from
 * real boxes; the app also learns new mappings when the user assigns a profile to a
 * scanned-but-unknown GTIN (stored in [pl.medlog.scan.GtinStore]).
 */
object SeedGtins {
    val map: Map<String, String> = mapOf(
        // Guardian 4 Sensor, REF MMT-7040 — confirmed from box (LOT HG9PQLL), 2026-09-08
        "00763000523794" to "guardian4",
        // MiniMed Quick-set 9 mm / 60 cm, REF MMT-397A — confirmed from label (LOT 6011821), 2026-11-26.
        // Other lengths have other GTINs; ProfileMatcher falls back to the REF for those.
        "05705244017573" to "quickset",
    )

    /** GTIN-14 / GTIN-13 comparison tolerant of a leading zero. */
    fun lookup(gtin: String, learned: Map<String, String>): String? {
        val norm = gtin.trimStart('0')
        val all = map + learned
        return all[gtin]
            ?: all.entries.firstOrNull { it.key.trimStart('0') == norm }?.value
    }

    /**
     * Whether saving a placement with [chosenProfileId] for a scanned [gtin] should teach the
     * app a new GTIN -> profile link: the code was unknown, or the user corrected the match.
     */
    fun shouldLearn(gtin: String?, chosenProfileId: String, learned: Map<String, String>): Boolean =
        gtin != null && lookup(gtin, learned) != chosenProfileId
}

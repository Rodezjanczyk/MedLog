package pl.medlog.scan

import pl.medlog.data.seed.SeedGtins

/**
 * Picks the built-in profile for a scanned label. Pure — tested in ProfileMatcherTest.
 *
 * Order: barcode/printed GTIN (seed + learned) → REF read by OCR → product name read by OCR.
 * The REF step matters when the barcode can't be decoded (glare, a label photographed off a
 * screen): REF is printed in large type and OCR reads it reliably. Only REFs confirmed from real
 * boxes are listed; other products are matched by name until someone sends a label (SPEC §15.6).
 */
object ProfileMatcher {
    private val byRef = listOf(
        Regex("""^MMT-?7040""", RegexOption.IGNORE_CASE) to "guardian4",
        // Quick-set REFs: MMT-386/387/396/397 (+ optional letter suffix, e.g. MMT-397A).
        Regex("""^MMT-?3(8[67]|9[67])""", RegexOption.IGNORE_CASE) to "quickset",
        Regex("""^MMT-?332""", RegexOption.IGNORE_CASE) to "res332",
        Regex("""^MMT-?342""", RegexOption.IGNORE_CASE) to "res342",
    )

    // First hit wins: more specific names first.
    private val byName = listOf(
        listOf("Extended Reservoir", "Zbiornik Extended") to "res342",
        listOf("Reservoir", "Zbiornik") to "res332",
        listOf("Simplera") to "simplera",
        listOf("Instinct") to "instinct",
        listOf("Guardian") to "guardian4",
        listOf("Silhouette") to "silhouette",
        listOf("Sure-T", "Sure T") to "suret",
        listOf("Mio Advance") to "mioadvance",
        listOf("Extended") to "extendedset",
        listOf("Quick") to "quickset",
    )

    fun match(
        gtin: String?,
        refNumber: String?,
        modelGuess: String?,
        learned: Map<String, String>,
    ): String? {
        gtin?.let { SeedGtins.lookup(it, learned) }?.let { return it }
        refNumber?.trim()?.let { ref ->
            byRef.firstOrNull { it.first.containsMatchIn(ref) }?.let { return it.second }
        }
        val guess = modelGuess ?: return null
        return byName.firstOrNull { (names, _) -> names.any { guess.contains(it, ignoreCase = true) } }?.second
    }
}

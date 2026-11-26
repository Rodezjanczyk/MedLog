package pl.medlog.scan

import pl.medlog.data.seed.SeedGtins

/**
 * Picks the built-in profile for a scanned label. Pure — tested in ProfileMatcherTest.
 *
 * Order: barcode/printed GTIN (seed + learned) → REF read by OCR → product name read by OCR.
 * The REF step matters when the barcode can't be decoded (glare, a label photographed off a
 * screen): REF is printed in large type and OCR reads it reliably.
 */
object ProfileMatcher {
    private val guardian4Ref = Regex("""^MMT-?7040""", RegexOption.IGNORE_CASE)
    // Quick-set REFs: MMT-386/387/396/397 (+ optional letter suffix, e.g. MMT-397A).
    private val quickSetRef = Regex("""^MMT-?3(8[67]|9[67])""", RegexOption.IGNORE_CASE)

    fun match(
        gtin: String?,
        refNumber: String?,
        modelGuess: String?,
        learned: Map<String, String>,
    ): String? {
        gtin?.let { SeedGtins.lookup(it, learned) }?.let { return it }
        refNumber?.trim()?.let { ref ->
            if (guardian4Ref.containsMatchIn(ref)) return "guardian4"
            if (quickSetRef.containsMatchIn(ref)) return "quickset"
        }
        val guess = modelGuess ?: return null
        return when {
            guess.contains("Guardian", ignoreCase = true) -> "guardian4"
            guess.contains("Quick", ignoreCase = true) -> "quickset"
            else -> null
        }
    }
}

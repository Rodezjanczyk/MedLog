package pl.medlog.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileMatcherTest {
    private val none = emptyMap<String, String>()

    @Test fun gtinWins() {
        assertEquals("guardian4", ProfileMatcher.match("00763000523794", "MMT-397A", null, none))
        assertEquals("quickset", ProfileMatcher.match("05705244017573", null, null, none))
    }

    @Test fun refWhenNoBarcode() {
        assertEquals("quickset", ProfileMatcher.match(null, "MMT-397A", null, none))
        assertEquals("quickset", ProfileMatcher.match(null, "MMT-386", null, none))
        assertEquals("guardian4", ProfileMatcher.match(null, "MMT-7040", null, none))
        assertEquals("guardian4", ProfileMatcher.match(null, "MMT-7040A", null, none))
    }

    @Test fun unknownGtinFallsBackToRef() {
        assertEquals("quickset", ProfileMatcher.match("05705244099999", "MMT-396A", null, none))
    }

    @Test fun nameAsLastResort() {
        assertEquals("quickset", ProfileMatcher.match(null, null, "MiniMed Quick-set", none))
        assertEquals("guardian4", ProfileMatcher.match(null, null, "Guardian 4 Sensor", none))
        assertEquals("mioadvance", ProfileMatcher.match(null, "MMT-243", "MiniMed Mio Advance", none))
        assertNull(ProfileMatcher.match(null, "MMT-999", "Something else", none))
    }

    @Test fun newProductsByName() {
        assertEquals("simplera", ProfileMatcher.match(null, null, "Simplera Sync", none))
        assertEquals("instinct", ProfileMatcher.match(null, null, "Instinct", none))
        assertEquals("silhouette", ProfileMatcher.match(null, null, "MiniMed Silhouette", none))
        assertEquals("suret", ProfileMatcher.match(null, null, "MiniMed Sure-T", none))
        assertEquals("extendedset", ProfileMatcher.match(null, null, "MiniMed Extended", none))
    }

    @Test fun reservoirsByRefAndName() {
        assertEquals("res332", ProfileMatcher.match(null, "MMT-332A", null, none))
        assertEquals("res342", ProfileMatcher.match(null, "MMT-342", null, none))
        assertEquals("res342", ProfileMatcher.match(null, null, "Zbiornik Extended 3,0 ml", none))
        // An Extended reservoir label must not be taken for the Extended infusion set.
        val r = LabelTextParser.parse("MiniMed Extended Reservoir 3.0 mL LOT 12345A")
        assertEquals("res342", ProfileMatcher.match(r.gtin, r.refNumber, r.modelGuess, none))
    }

    /** OCR text of the real Quick-set label scanned on 2026-11-26 (photographed off a screen). */
    @Test fun realQuickSetLabelText() {
        val text = """
            Medtronic
            MiniMed Quick-set 23in. (60cm) Infusion Set
            GTIN 05705244017573
            REF MMT-397A
            LOT 6011821
            2025-02-01
            2028-01-01
            9mm
        """.trimIndent()
        val r = LabelTextParser.parse(text)
        assertEquals("05705244017573", r.gtin)
        assertEquals("MMT-397A", r.refNumber)
        assertEquals("6011821", r.lot)
        assertEquals("2028-01-01", r.expiryDate)
        assertEquals("2025-02-01", r.productionDate)
        assertEquals("quickset", ProfileMatcher.match(r.gtin, r.refNumber, r.modelGuess, none))
    }

    @Test fun guardianLabelTextStillParses() {
        val r = LabelTextParser.parse("REF MMT-7040 (10) LOT HG9S7NT 2026-09-03 (17) 2027-09-03 (01) 00763000523794")
        assertEquals("00763000523794", r.gtin)
        assertEquals("guardian4", ProfileMatcher.match(r.gtin, r.refNumber, r.modelGuess, none))
    }
}

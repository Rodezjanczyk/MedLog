package pl.medlog.data.seed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeedGtinsTest {

    @Test
    fun guardian4_isSeeded_toleratingLeadingZero() {
        assertEquals("guardian4", SeedGtins.lookup("00763000523794", emptyMap()))
        assertEquals("guardian4", SeedGtins.lookup("0763000523794", emptyMap()))
    }

    @Test
    fun learnsUnknownBox_andCorrections_butNotKnownMatches() {
        assertTrue(SeedGtins.shouldLearn("00643169001234", "quickset", emptyMap()))
        assertFalse(SeedGtins.shouldLearn("00643169001234", "quickset", mapOf("00643169001234" to "quickset")))
        assertFalse(SeedGtins.shouldLearn("00763000523794", "guardian4", emptyMap()))
        // User picked another profile for a known code → the correction is remembered.
        assertTrue(SeedGtins.shouldLearn("00763000523794", "guardian3", emptyMap()))
        assertFalse(SeedGtins.shouldLearn(null, "guardian4", emptyMap()))
    }

    @Test
    fun learnedLinkOverridesSeed() {
        assertEquals("guardian3", SeedGtins.lookup("00763000523794", mapOf("00763000523794" to "guardian3")))
    }
}

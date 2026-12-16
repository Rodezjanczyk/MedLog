package pl.medlog.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.medlog.report.ReportFixtures
import java.time.Instant

class SensorGapTest {
    private val fell = Instant.parse("2026-12-16T13:05:00Z")

    private fun sensor(id: String, applied: String, removed: Instant?, outcome: Outcome? = Outcome.SCHEDULED) =
        ReportFixtures.sensor(removedAt = removed, outcome = outcome.takeIf { removed != null })
            .copy(id = id, appliedAt = Instant.parse(applied))

    @Test fun afterFallingOff_gapStartsWhenItFell() {
        val gap = SensorGap.of(listOf(sensor("a", "2026-12-14T08:00:00Z", fell, Outcome.DISLODGED)))!!
        assertEquals(fell, gap.since)
        assertEquals("a", gap.last.id)
        assertTrue(gap.fellOff)
    }

    @Test fun activeSensor_noGap() {
        assertNull(SensorGap.of(listOf(
            sensor("old", "2026-12-14T08:00:00Z", fell, Outcome.DISLODGED),
            sensor("new", "2026-12-16T15:00:00Z", null),
        )))
    }

    @Test fun neverASensor_noGap() {
        assertNull(SensorGap.of(emptyList()))
        val set = sensor("set", "2026-12-14T08:00:00Z", fell, Outcome.DISLODGED).copy(category = Category.INFUSION_SET)
        assertNull(SensorGap.of(listOf(set)))
    }

    @Test fun activeSetDoesNotHideTheGap() {
        val set = sensor("set", "2026-12-16T15:00:00Z", null).copy(category = Category.INFUSION_SET)
        val old = sensor("a", "2026-12-14T08:00:00Z", fell, Outcome.DISLODGED)
        assertEquals("a", SensorGap.of(listOf(set, old))?.last?.id)
    }

    @Test fun severalOldSensors_theLastClosedCounts() {
        val a = sensor("a", "2026-12-01T08:00:00Z", Instant.parse("2026-12-08T08:00:00Z"))
        val b = sensor("b", "2026-12-08T08:00:00Z", fell, Outcome.DISLODGED)
        val c = sensor("c", "2026-11-20T08:00:00Z", Instant.parse("2026-11-27T08:00:00Z"), Outcome.DISLODGED)
        for (order in listOf(listOf(a, b, c), listOf(b, c, a), listOf(c, a, b))) {
            assertEquals("b", SensorGap.of(order)?.last?.id)
        }
    }

    @Test fun lastOneRemovedAsPlanned_isNotAFallOff() {
        val gap = SensorGap.of(listOf(
            sensor("a", "2026-12-01T08:00:00Z", Instant.parse("2026-12-03T08:00:00Z"), Outcome.DISLODGED),
            sensor("b", "2026-12-04T08:00:00Z", fell, Outcome.SCHEDULED),
        ))!!
        assertFalse(gap.fellOff)
    }
}

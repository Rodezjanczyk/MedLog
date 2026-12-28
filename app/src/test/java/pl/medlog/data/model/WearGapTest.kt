package pl.medlog.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.medlog.report.ReportFixtures
import java.time.Instant

class WearGapTest {
    private val fell = Instant.parse("2026-12-16T13:05:00Z")

    private fun sensor(id: String, applied: String, removed: Instant?, outcome: Outcome? = Outcome.SCHEDULED) =
        ReportFixtures.sensor(removedAt = removed, outcome = outcome.takeIf { removed != null })
            .copy(id = id, appliedAt = Instant.parse(applied))

    @Test fun afterFallingOff_gapStartsWhenItFell() {
        val gap = WearGap.of(listOf(sensor("a", "2026-12-14T08:00:00Z", fell, Outcome.DISLODGED)))!!
        assertEquals(fell, gap.since)
        assertEquals("a", gap.last.id)
        assertTrue(gap.fellOff)
    }

    @Test fun activeSensor_noGap() {
        assertNull(WearGap.of(listOf(
            sensor("old", "2026-12-14T08:00:00Z", fell, Outcome.DISLODGED),
            sensor("new", "2026-12-16T15:00:00Z", null),
        )))
    }

    @Test fun neverASensor_noGap() {
        assertNull(WearGap.of(emptyList()))
        val set = sensor("set", "2026-12-14T08:00:00Z", fell, Outcome.DISLODGED).copy(category = Category.INFUSION_SET)
        assertNull(WearGap.of(listOf(set)))
    }

    @Test fun activeSetDoesNotHideTheGap() {
        val set = sensor("set", "2026-12-16T15:00:00Z", null).copy(category = Category.INFUSION_SET)
        val old = sensor("a", "2026-12-14T08:00:00Z", fell, Outcome.DISLODGED)
        assertEquals("a", WearGap.of(listOf(set, old))?.last?.id)
    }

    @Test fun severalOldSensors_theLastClosedCounts() {
        val a = sensor("a", "2026-12-01T08:00:00Z", Instant.parse("2026-12-08T08:00:00Z"))
        val b = sensor("b", "2026-12-08T08:00:00Z", fell, Outcome.DISLODGED)
        val c = sensor("c", "2026-11-20T08:00:00Z", Instant.parse("2026-11-27T08:00:00Z"), Outcome.DISLODGED)
        for (order in listOf(listOf(a, b, c), listOf(b, c, a), listOf(c, a, b))) {
            assertEquals("b", WearGap.of(order)?.last?.id)
        }
    }

    @Test fun lastOneRemovedAsPlanned_isNotAFallOff() {
        val gap = WearGap.of(listOf(
            sensor("a", "2026-12-01T08:00:00Z", Instant.parse("2026-12-03T08:00:00Z"), Outcome.DISLODGED),
            sensor("b", "2026-12-04T08:00:00Z", fell, Outcome.SCHEDULED),
        ))!!
        assertFalse(gap.fellOff)
    }

    // --- infusion sets ---

    private fun set(id: String, applied: String, removed: Instant?, outcome: Outcome? = Outcome.SCHEDULED) =
        sensor(id, applied, removed, outcome).copy(category = Category.INFUSION_SET)

    @Test fun setTakenOffAnyWay_showsTheGap() {
        for (o in listOf(Outcome.SCHEDULED, Outcome.DISLODGED, Outcome.FAILED)) {
            val gap = WearGap.of(listOf(set("s", "2026-12-14T08:00:00Z", fell, o)), Category.INFUSION_SET)!!
            assertEquals(fell, gap.since)
            assertTrue(gap.showOnToday)
        }
    }

    @Test fun activeSet_noGap() {
        assertNull(WearGap.of(listOf(
            set("old", "2026-12-10T08:00:00Z", fell),
            set("new", "2026-12-16T15:00:00Z", null),
        ), Category.INFUSION_SET))
    }

    @Test fun sensorTakenOffAnyWay_showsTheGap() {
        for (o in listOf(Outcome.SCHEDULED, Outcome.DISLODGED, Outcome.FAILED)) {
            val gap = WearGap.of(listOf(sensor("a", "2026-12-08T08:00:00Z", fell, o)))!!
            assertEquals(fell, gap.since)
            assertTrue(gap.showOnToday)
            assertEquals(o == Outcome.DISLODGED, gap.fellOff)
        }
    }

    @Test fun reservoirGap_neverShown() {
        val res = sensor("r", "2026-12-08T08:00:00Z", fell).copy(category = Category.RESERVOIR)
        assertFalse(WearGap.of(listOf(res), Category.RESERVOIR)!!.showOnToday)
    }

    @Test fun setAndSensorGapsAreIndependent() {
        val all = listOf(
            set("s", "2026-12-14T08:00:00Z", fell),
            sensor("a", "2026-12-15T08:00:00Z", null),
        )
        assertEquals("s", WearGap.of(all, Category.INFUSION_SET)?.last?.id)
        assertNull(WearGap.of(all, Category.CGM_SENSOR))
    }

    @Test fun activeReservoirDoesNotHideTheSetGap() {
        val res = set("r", "2026-12-14T08:00:00Z", null).copy(category = Category.RESERVOIR)
        assertEquals("s", WearGap.of(listOf(res, set("s", "2026-12-14T08:00:00Z", fell)), Category.INFUSION_SET)?.last?.id)
        assertNull(WearGap.of(listOf(res), Category.INFUSION_SET))
    }

    @Test fun latestRemovedSetWins() {
        val a = set("a", "2026-12-08T08:00:00Z", Instant.parse("2026-12-11T08:00:00Z"))
        val b = set("b", "2026-12-11T08:00:00Z", fell)
        assertEquals("b", WearGap.of(listOf(b, a), Category.INFUSION_SET)?.last?.id)
    }
}

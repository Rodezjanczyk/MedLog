package pl.medlog.data.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.medlog.data.db.EventEntity
import pl.medlog.data.model.BodySite
import pl.medlog.data.model.Category
import pl.medlog.data.model.ENTITY_PLACEMENT
import pl.medlog.data.model.EventType
import pl.medlog.data.model.Outcome
import java.time.Instant

class ProjectorDislodgedTest {
    private val applied = ms("2026-12-14T08:00:00Z")
    private val fell = ms("2026-12-16T13:05:00Z")
    private val logged = ms("2026-12-16T13:20:00Z")
    private val replaced = ms("2026-12-16T15:30:00Z")

    private fun ms(s: String) = Instant.parse(s).toEpochMilli()
    private var seq = 0L

    private fun event(type: EventType, placement: String, createdAt: Long, payload: String): EventEntity {
        seq++
        return EventEntity("e$seq", "dev", seq, createdAt, type.name, ENTITY_PLACEMENT, placement, payload)
    }

    private fun sensor(id: String, at: Long) = event(
        EventType.PLACEMENT_APPLIED, id, at,
        Payloads.applied(
            "guardian4", Category.CGM_SENSOR, "Medtronic", "Guardian 4", null, null, null, null,
            BodySite.ARM_LEFT, at, 168, 12, null, null,
        ),
    )

    @Test fun savesWhenItFell_notWhenItWasLogged() {
        val result = Projector.project(listOf(
            sensor("a", applied),
            event(EventType.PLACEMENT_DISLODGED, "a", logged, Payloads.dislodged(fell, "pod prysznicem")),
        ))
        val row = result.placements.single()
        assertEquals(fell, row.removedAt)
        assertEquals(Outcome.DISLODGED.name, row.outcome)
        val entry = result.timeline.last()
        assertEquals(fell, entry.at)
        assertEquals("pod prysznicem", entry.note)
    }

    @Test fun fellOff_gap_newSensor_bothKeepTheirTimes() {
        // Same order as the replacement form: the new sensor is logged first, then the old one is closed.
        val rows = Projector.project(listOf(
            sensor("a", applied),
            sensor("b", replaced),
            event(EventType.PLACEMENT_DISLODGED, "a", replaced + 1, Payloads.dislodged(fell, null)),
        )).placements.associateBy { it.id }
        assertEquals(applied, rows.getValue("a").appliedAt)
        assertEquals(fell, rows.getValue("a").removedAt)
        assertEquals(replaced, rows.getValue("b").appliedAt)
        assertNull(rows.getValue("b").removedAt)
    }
}

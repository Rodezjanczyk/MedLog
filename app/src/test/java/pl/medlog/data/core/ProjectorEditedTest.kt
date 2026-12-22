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
import pl.medlog.data.settings.MedlogSettings
import pl.medlog.report.WarrantyClaim
import java.time.Duration
import java.time.Instant

class ProjectorEditedTest {
    private val hour = 3_600_000L
    private val applied = ms("2026-12-14T08:00:00Z")
    private val fell = ms("2026-12-16T13:00:00Z")
    private var seq = 0L

    private fun ms(s: String) = Instant.parse(s).toEpochMilli()

    private fun event(type: EventType, createdAt: Long, payload: String): EventEntity {
        seq++
        return EventEntity("e$seq", "dev", seq, createdAt, type.name, ENTITY_PLACEMENT, "a", payload)
    }

    private fun sensor() = event(
        EventType.PLACEMENT_APPLIED, applied + 60_000,
        Payloads.applied(
            "guardian4", Category.CGM_SENSOR, "Medtronic", "Guardian 4", "MMT-7040", "LOT1", "SN1", "2027-03-31",
            BodySite.ARM_LEFT, applied, 168, 12, null, "stara",
        ),
    )

    private fun edit(vararg fields: Pair<String, Any?>) =
        event(EventType.PLACEMENT_EDITED, fell + hour, Payloads.edited(mapOf(*fields)))

    @Test fun onlyGivenFieldsChange_nullClears() {
        val row = Projector.project(listOf(sensor(), edit("site" to "ARM_RIGHT", "lot" to null))).placements.single()
        assertEquals("ARM_RIGHT", row.site)
        assertNull(row.lot)
        assertEquals("SN1", row.serialNumber)
        assertEquals("2027-03-31", row.expiryDate)
        assertEquals("stara", row.note)
        assertEquals(applied, row.appliedAt)
    }

    @Test fun appliedDate_movesPlannedChangeAndTimeline() {
        val at = applied - 24 * hour
        val result = Projector.project(listOf(sensor(), edit("appliedAt" to at)))
        val row = result.placements.single()
        assertEquals(at, row.appliedAt)
        assertEquals(at + 168 * hour, row.plannedChangeAt)
        assertEquals(at, result.timeline.first().at)
    }

    @Test fun wearHours_movesPlannedChange() {
        val row = Projector.project(listOf(sensor(), edit("wearHours" to 144))).placements.single()
        assertEquals(applied + 144 * hour, row.plannedChangeAt)
    }

    @Test fun end_isCorrected_alsoInWarrantyClaim() {
        val result = Projector.project(listOf(
            sensor(),
            event(EventType.PLACEMENT_DISLODGED, fell, Payloads.dislodged(fell, "pod prysznicem")),
            edit("removedAt" to fell - 3 * hour),
        ))
        val p = result.placements.single().toDomain()
        assertEquals(Outcome.DISLODGED, p.outcome)
        assertEquals(fell - 3 * hour, p.removedAt!!.toEpochMilli())
        val claim = WarrantyClaim.build(
            p, result.timeline.map { it.toDomain() }, MedlogSettings(), emptyList(), Instant.ofEpochMilli(fell + 5 * hour),
        )
        assertEquals(p.removedAt, claim.endAt)
        assertEquals(Duration.ofHours(50), claim.worn)
        assertEquals("pod prysznicem", claim.failureNote)
        assertEquals(emptyList<Any>(), claim.progress) // the correction itself is not part of the claim
    }

    @Test fun end_doesNotCloseAWornOne() {
        val row = Projector.project(listOf(sensor(), edit("removedAt" to fell))).placements.single()
        assertNull(row.removedAt)
        assertNull(row.outcome)
    }

    @Test fun latestCorrectionWins_eachShowsItsOwnChange() {
        val result = Projector.project(listOf(sensor(), edit("site" to "ARM_RIGHT"), edit("site" to "ABDOMEN_LEFT", "note" to null)))
        assertEquals("ABDOMEN_LEFT", result.placements.single().site)
        val edits = result.timeline.filter { it.type == EventType.PLACEMENT_EDITED.name }.map { EditDiff.decode(it.note) }
        assertEquals(listOf(EditDiff.Change("site", "ARM_LEFT", "ARM_RIGHT")), edits[0])
        assertEquals(
            listOf(EditDiff.Change("site", "ARM_RIGHT", "ABDOMEN_LEFT"), EditDiff.Change("note", "stara", null)),
            edits[1],
        )
    }

    @Test fun diff_unreadableNote_isEmpty() {
        assertEquals(emptyList<Any>(), EditDiff.decode(null))
        assertEquals(emptyList<Any>(), EditDiff.decode("zwykły tekst"))
    }
}

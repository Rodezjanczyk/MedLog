package pl.medlog.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.medlog.data.model.PlacementEdit.Linked
import pl.medlog.data.model.PlacementEdit.Problem
import java.time.Duration
import java.time.Instant

class PlacementEditTest {
    private val now = Instant.parse("2026-12-22T12:00:30Z")
    private val applied = Instant.parse("2026-12-20T08:00:15.123Z")
    private val previousApplied = Instant.parse("2026-12-17T08:00:00Z")

    private fun placement(
        id: String = "a",
        category: Category = Category.INFUSION_SET,
        at: Instant = applied,
        removedAt: Instant? = null,
    ) = Placement(
        id = id, profileId = "quickset", category = category, manufacturer = "Medtronic", model = "MiniMed Quick-set",
        refNumber = "MMT-386/387/396/397", lot = "L1", serialNumber = null, expiryDate = null, site = BodySite.THIGH_LEFT,
        appliedAt = at, wearHours = 72, warnBeforeHours = 12, removedAt = removedAt,
        outcome = removedAt?.let { Outcome.SCHEDULED }, barcodeRaw = null, note = null,
    )

    private val none = Linked()
    private fun hours(n: Long) = Duration.ofHours(n)

    @Test fun untouched_savesNothing() {
        for (p in listOf(placement(), placement(removedAt = applied.plus(hours(5))))) {
            val d = PlacementEdit.draftOf(p)
            assertNull(PlacementEdit.problem(p, d, none, now))
            assertTrue(PlacementEdit.changes(p, d, none, now).isEmpty())
        }
    }

    @Test fun samePickedMinute_isNotAChange() {
        val p = placement()
        val d = PlacementEdit.draftOf(p).copy(appliedAt = Instant.parse("2026-12-20T08:00:00Z"))
        assertTrue(PlacementEdit.changes(p, d, none, now).isEmpty())
    }

    @Test fun onlyChangedFieldsAreSaved() {
        val p = placement()
        val d = PlacementEdit.draftOf(p).copy(site = BodySite.THIGH_RIGHT, lot = " ", expiryDate = "20270331")
        assertEquals(
            mapOf("a" to mapOf("site" to "THIGH_RIGHT", "lot" to null, "expiryDate" to "2027-03-31")),
            PlacementEdit.changes(p, d, none, now),
        )
    }

    @Test fun product_bringsItsRefAndMaker() {
        val p = placement()
        val new = ProductProfile("extendedset", Category.INFUSION_SET, "Medtronic", "MiniMed Extended", "", 168, 12)
        val fields = PlacementEdit.changes(p, PlacementEdit.draftOf(p).copy(product = new, wearHours = 168), none, now).getValue("a")
        assertEquals("extendedset", fields["profileId"])
        assertEquals("MiniMed Extended", fields["model"])
        assertTrue(fields.containsKey("refNumber") && fields["refNumber"] == null)
        assertEquals(168, fields["wearHours"])
    }

    @Test fun dateLimits() {
        val worn = placement()
        fun p1(at: Instant) = PlacementEdit.problem(worn, PlacementEdit.draftOf(worn).copy(appliedAt = at), none, now)
        assertEquals(Problem.APPLIED_IN_FUTURE, p1(now.plusSeconds(60)))
        assertNull(p1(now.plusSeconds(20))) // same minute as now

        val closed = placement(removedAt = applied.plus(hours(10)))
        val d = PlacementEdit.draftOf(closed)
        assertEquals(Problem.REMOVED_IN_FUTURE, PlacementEdit.problem(closed, d.copy(removedAt = now.plusSeconds(60)), none, now))
        assertEquals(Problem.REMOVED_BEFORE_APPLIED, PlacementEdit.problem(closed, d.copy(removedAt = applied.minusSeconds(60)), none, now))
        assertEquals(Problem.REMOVED_BEFORE_APPLIED, PlacementEdit.problem(closed, d.copy(appliedAt = applied.plus(hours(11))), none, now))
    }

    @Test fun savedTimesStayInsideTheLimits() {
        val worn = placement()
        val nowish = PlacementEdit.changes(worn, PlacementEdit.draftOf(worn).copy(appliedAt = now.plusSeconds(20)), none, now)
        assertEquals(now.toEpochMilli(), nowish.getValue("a")["appliedAt"])

        val closed = placement(removedAt = applied.plus(hours(10)))
        val sameMinute = PlacementEdit.draftOf(closed).copy(removedAt = Instant.parse("2026-12-20T08:00:00Z"))
        assertEquals(applied.toEpochMilli(), PlacementEdit.changes(closed, sameMinute, none, now).getValue("a")["removedAt"])
    }

    @Test fun replacement_previousEndFollowsTheNewDate() {
        val new = placement("new")
        val old = placement("old", at = previousApplied, removedAt = applied)
        val older = placement("older", at = previousApplied.minus(hours(72)), removedAt = previousApplied)
        val sensor = placement("sensor", Category.CGM_SENSOR, previousApplied, removedAt = applied)
        val linked = PlacementEdit.linked(new, listOf(new, old, older, sensor))
        assertEquals(listOf("old"), linked.endedThen.map { it.id })

        val at = applied.minus(hours(24))
        val d = PlacementEdit.draftOf(new).copy(appliedAt = at)
        assertNull(PlacementEdit.problem(new, d, linked, now))
        assertEquals(
            mapOf("new" to mapOf("appliedAt" to at.toEpochMilli()), "old" to mapOf("removedAt" to at.toEpochMilli())),
            PlacementEdit.changes(new, d, linked, now),
        )
        assertEquals(setOf("new"), PlacementEdit.changes(new, d, none, now).keys)

        val tooEarly = d.copy(appliedAt = previousApplied.minusSeconds(60))
        assertEquals(Problem.BEFORE_PREVIOUS, PlacementEdit.problem(new, tooEarly, linked, now))
        assertNull(PlacementEdit.problem(new, tooEarly, none, now))
    }

    @Test fun set_takesItsReservoirAlong_butNotTheOtherWayRound() {
        val set = placement("set")
        val res = placement("res", Category.RESERVOIR)
        val oldRes = placement("oldRes", Category.RESERVOIR, previousApplied, removedAt = applied)
        val all = listOf(set, res, oldRes)
        val linked = PlacementEdit.linked(set, all)
        assertEquals(listOf("res"), linked.appliedThen.map { it.id })
        assertEquals(listOf("oldRes"), linked.endedThen.map { it.id })
        assertEquals(Linked(endedThen = listOf(oldRes)), PlacementEdit.linked(res, all))
    }

    @Test fun expiry() {
        assertEquals("2027-03-31", PlacementEdit.parseExpiry(" 2027-03-31 "))
        assertNull(PlacementEdit.parseExpiry("2027-02-30"))
        assertNull(PlacementEdit.parseExpiry("31.03.2027"))
        val p = placement()
        assertEquals(Problem.BAD_EXPIRY, PlacementEdit.problem(p, PlacementEdit.draftOf(p).copy(expiryDate = "2027"), none, now))
        // An old odd value does not block correcting something else.
        val odd = p.copy(expiryDate = "03/2027")
        assertNull(PlacementEdit.problem(odd, PlacementEdit.draftOf(odd).copy(site = BodySite.ABDOMEN_LEFT), none, now))
    }
}

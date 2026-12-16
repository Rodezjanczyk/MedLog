package pl.medlog.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.medlog.data.model.DislodgeTime.Exact
import pl.medlog.data.model.DislodgeTime.MinutesAgo
import pl.medlog.data.model.DislodgeTime.Problem
import pl.medlog.data.model.DislodgeTime.WithReplacement
import java.time.Instant

class DislodgeTimeTest {
    private val applied = Instant.parse("2026-12-16T08:00:30Z")
    private val now = Instant.parse("2026-12-16T13:20:10Z")

    private fun ok(at: Instant, r: DislodgeTime.Resolved) {
        assertNull(r.problem)
        assertEquals(at, r.at)
    }

    @Test fun minutesAgo_countFromTheMomentOfSaving() {
        ok(now, MinutesAgo(0).resolve(now, applied))
        ok(now.minusSeconds(900), MinutesAgo(15).resolve(now, applied))
        // The dialog stayed open for 5 minutes: the same choice gives a time 5 minutes later.
        val later = now.plusSeconds(300)
        ok(later.minusSeconds(900), MinutesAgo(15).resolve(later, applied))
    }

    @Test fun beforeApplied_isRejected() {
        assertEquals(Problem.BEFORE_APPLIED, Exact(applied.minusSeconds(60)).resolve(now, applied).problem)
        assertEquals(Problem.BEFORE_APPLIED, MinutesAgo(99_999).resolve(now, applied).problem)
    }

    @Test fun inTheFuture_isRejected() {
        assertEquals(Problem.IN_FUTURE, Exact(now.plusSeconds(60)).resolve(now, applied).problem)
    }

    @Test fun exactlyWhenApplied_isFine() {
        ok(applied, Exact(applied).resolve(now, applied))
    }

    @Test fun pickerDropsSeconds_sameMinuteAsAppliedIsFine() {
        // Applied 08:00:30, picked "08:00" = 08:00:00: saved as the applied time, never before it.
        ok(applied, Exact(Instant.parse("2026-12-16T08:00:00Z")).resolve(now, applied))
    }

    @Test fun emptyMinutesField_cannotBeSaved() {
        val r = MinutesAgo(null).resolve(now, applied)
        assertEquals(Problem.MISSING, r.problem)
        assertNull(r.at)
    }

    @Test fun replacement_defaultsToTheNewOnesTime() {
        val replaced = now.minusSeconds(600)
        ok(replaced, WithReplacement.resolve(now, applied, replaced))
    }

    @Test fun replacement_gapBeforeTheNewOneIsKept() {
        ok(now.minusSeconds(3600), MinutesAgo(60).resolve(now, applied, now))
    }

    @Test fun replacement_afterTheNewOneIsRejected() {
        val replaced = now.minusSeconds(3600)
        assertEquals(Problem.AFTER_REPLACEMENT, MinutesAgo(15).resolve(now, applied, replaced).problem)
    }

    @Test fun replacement_newOneInTheFutureOrBeforeTheOldOne_isRejected() {
        assertEquals(Problem.IN_FUTURE, WithReplacement.resolve(now, applied, now.plusSeconds(600)).problem)
        assertEquals(Problem.BEFORE_APPLIED, WithReplacement.resolve(now, applied, applied.minusSeconds(600)).problem)
    }

    @Test fun minutesField_readsDigitsOnly() {
        assertEquals(MinutesAgo(45), DislodgeTime.parseMinutes("45"))
        assertEquals(MinutesAgo(45), DislodgeTime.parseMinutes("045"))
        assertEquals(MinutesAgo(45), DislodgeTime.parseMinutes("-4,5 "))
        assertEquals(MinutesAgo(0), DislodgeTime.parseMinutes("0"))
        assertEquals(MinutesAgo(null), DislodgeTime.parseMinutes(""))
        assertEquals(MinutesAgo(12_345), DislodgeTime.parseMinutes("1234567"))
    }
}

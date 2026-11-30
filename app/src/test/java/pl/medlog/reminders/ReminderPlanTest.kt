package pl.medlog.reminders

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.medlog.reminders.ReminderPlan.Slot

class ReminderPlanTest {

    private val h = 3_600_000L
    private val planned = 1_000 * h

    private fun daily(now: Long) = ReminderPlan.forPlacement(planned, 12, now).single { it.slot == Slot.OVERDUE_DAILY }

    @Test
    fun beforeDue_allSlotsAtFixedOffsets() {
        val plan = ReminderPlan.forPlacement(planned, 12, now = planned - 50 * h)
        assertEquals(planned - 12 * h, plan.single { it.slot == Slot.WARN }.at)
        assertEquals(planned, plan.single { it.slot == Slot.DUE }.at)
        assertEquals(planned + 12 * h, plan.single { it.slot == Slot.OVERDUE_12 }.at)
        assertEquals(planned + 24 * h, daily(planned - 50 * h).at)
        assertEquals(1, daily(planned - 50 * h).daysOverdue)
    }

    @Test
    fun dailyNudge_alwaysTheNextOneAfterNow() {
        assertEquals(planned + 24 * h, daily(planned + 23 * h).at)
        // Fired at exactly +24 h → the next one is +48 h, so it never repeats immediately.
        assertEquals(planned + 48 * h, daily(planned + 24 * h).at)
        assertEquals(2, daily(planned + 24 * h).daysOverdue)
        assertEquals(planned + 6 * 24 * h, daily(planned + 5 * 24 * h + 3 * h).at)
        assertEquals(6, daily(planned + 5 * 24 * h + 3 * h).daysOverdue)
    }

    @Test
    fun dailyNudge_neverEnds() {
        val now = planned + 400 * 24 * h + 1
        assertEquals(planned + 401 * 24 * h, daily(now).at)
    }

    @org.junit.Test
    fun onlyInfusionSetsGetReminders() {
        org.junit.Assert.assertTrue(ReminderPlan.remindsFor(pl.medlog.data.model.Category.INFUSION_SET))
        org.junit.Assert.assertFalse(ReminderPlan.remindsFor(pl.medlog.data.model.Category.CGM_SENSOR))
        org.junit.Assert.assertFalse(ReminderPlan.remindsFor(pl.medlog.data.model.Category.RESERVOIR, sensorReminders = true))
    }

    @Test fun sensorRemindersWhenTurnedOn() {
        org.junit.Assert.assertTrue(ReminderPlan.remindsFor(pl.medlog.data.model.Category.CGM_SENSOR, sensorReminders = true))
    }
}

package pl.medlog.reminders

/**
 * When to remind about one active placement. Pure (epoch millis in, millis out) so the
 * schedule can be unit-tested; [ReminderScheduler] adds quiet hours and the AlarmManager calls.
 *
 * Overdue nudges: one at +12 h, then one every 24 h until the placement is removed. Only the
 * next daily nudge is planned; [ReminderReceiver] reschedules after each one fires.
 */
object ReminderPlan {

    enum class Slot { WARN, DUE, OVERDUE_12, OVERDUE_DAILY }

    /** [daysOverdue] is set for [Slot.OVERDUE_DAILY] only. */
    data class Planned(val slot: Slot, val at: Long, val daysOverdue: Int = 0)

    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR

    /**
     * Only infusion sets get change reminders. Guardian 4 ends itself and the pump alerts,
     * so sensor reminders would be noise (owner decision, 2026-11-26).
     */
    fun remindsFor(category: pl.medlog.data.model.Category): Boolean =
        category == pl.medlog.data.model.Category.INFUSION_SET

    fun forPlacement(plannedChangeAt: Long, warnBeforeHours: Int, now: Long): List<Planned> {
        val days = if (now < plannedChangeAt + DAY) 1 else ((now - plannedChangeAt) / DAY + 1).toInt()
        return listOf(
            Planned(Slot.WARN, plannedChangeAt - warnBeforeHours * HOUR),
            Planned(Slot.DUE, plannedChangeAt),
            Planned(Slot.OVERDUE_12, plannedChangeAt + 12 * HOUR),
            Planned(Slot.OVERDUE_DAILY, plannedChangeAt + days * DAY, daysOverdue = days),
        )
    }
}

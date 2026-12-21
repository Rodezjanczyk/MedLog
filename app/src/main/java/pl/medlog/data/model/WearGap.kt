package pl.medlog.data.model

import java.time.Instant

/**
 * Time without a set or a sensor: from the moment the last one of [category] came off until a
 * new one is applied. Always derived from placements, never stored. Pure — tested in WearGapTest.
 */
data class WearGap(
    val category: Category,
    /** The one that was worn last (its details screen has the history and warranty report). */
    val last: Placement,
    val since: Instant,
) {
    val fellOff: Boolean get() = last.outcome == Outcome.DISLODGED

    /**
     * Whether Today shows the "Bez … od" card. A set is always needed, so any way it ended
     * counts; a sensor only after it fell off (a planned end of a sensor is the usual case).
     */
    val showOnToday: Boolean
        get() = when (category) {
            Category.INFUSION_SET -> true
            Category.CGM_SENSOR -> fellOff
            else -> false
        }

    companion object {
        /** Null while one of [category] is worn, or when there has never been one. */
        fun of(placements: List<Placement>, category: Category = Category.CGM_SENSOR): WearGap? {
            val mine = placements.filter { it.category == category }
            if (mine.any { it.isActive }) return null
            return mine
                .maxWithOrNull(compareBy<Placement> { it.removedAt }.thenBy { it.appliedAt })
                ?.let { last -> last.removedAt?.let { WearGap(category, last, it) } }
        }
    }
}

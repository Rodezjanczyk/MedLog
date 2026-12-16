package pl.medlog.data.model

import java.time.Instant

/**
 * Time without a CGM sensor: from the moment the last one came off until a new one is applied.
 * Always derived from placements, never stored. Pure — tested in SensorGapTest.
 */
data class SensorGap(
    /** The sensor that was worn last (its details screen has the warranty report). */
    val last: Placement,
    val since: Instant,
) {
    val fellOff: Boolean get() = last.outcome == Outcome.DISLODGED

    companion object {
        /** Null while a sensor is worn, or when there has never been one. */
        fun of(placements: List<Placement>): SensorGap? {
            val sensors = placements.filter { it.category == Category.CGM_SENSOR }
            if (sensors.any { it.isActive }) return null
            return sensors
                .maxWithOrNull(compareBy<Placement> { it.removedAt }.thenBy { it.appliedAt })
                ?.let { last -> last.removedAt?.let { SensorGap(last, it) } }
        }
    }
}

package pl.medlog.data.model

import java.time.Duration
import java.time.Instant

/** How far back the statistics look, by the day a set/sensor came off. */
enum class StatsPeriod(val plLabel: String, val days: Long?) {
    ALL("Wszystko", null),
    LAST_90("Ostatnie 90 dni", 90),
    LAST_30("Ostatnie 30 dni", 30),
}

/**
 * How long one product really lasts. Only finished placements count: one still worn would pull
 * the average down. Always derived from placements, never stored. Pure — tested in WearStatsTest.
 */
data class WearStats(
    val category: Category,
    val model: String,
    /** Finished placements. */
    val count: Int,
    /** Null only when every entry has its times the wrong way round. */
    val average: Duration?,
    val shortest: Duration?,
    val longest: Duration?,
    /** Declared wear time of the most recent one. */
    val plannedWear: Duration,
    val fellOff: Int,
    val failed: Int,
    /** Average wear of those that fell off or failed. */
    val averageToProblem: Duration?,
    /** Placements with at least one skin reaction logged. */
    val withReaction: Int,
    /** Most used site first. */
    val sites: List<SiteStats>,
) {
    val removedAsPlanned: Int get() = count - fellOff - failed
    val problems: Int get() = fellOff + failed

    /** With so few entries one more can change the average a lot; the screen says so. */
    val fewEntries: Boolean get() = count < FEW

    data class SiteStats(val site: BodySite, val count: Int, val average: Duration?, val problems: Int)

    companion object {
        private const val FEW = 5
        private val categories = listOf(Category.INFUSION_SET, Category.CGM_SENSOR)

        /**
         * One entry per product (sets first, then sensors; the most recently used product first),
         * because a 3-day and a 7-day set have no meaningful common average.
         */
        fun of(
            placements: List<Placement>,
            reactionIds: Set<String>,
            period: StatsPeriod,
            now: Instant,
        ): List<WearStats> {
            val from = period.days?.let { now.minus(Duration.ofDays(it)) }
            return placements
                .filter { it.category in categories }
                .filter { p -> p.removedAt?.let { from == null || !it.isBefore(from) } ?: false }
                .groupBy { it.category to it.productName.lowercase() }
                .values
                .map { it.sortedByDescending(Placement::appliedAt) }
                .sortedWith(
                    compareBy<List<Placement>> { categories.indexOf(it.first().category) }
                        .thenByDescending { it.first().appliedAt },
                )
                .map { group -> forProduct(group, reactionIds) }
        }

        private fun forProduct(newestFirst: List<Placement>, reactionIds: Set<String>): WearStats {
            val newest = newestFirst.first()
            val worn = newestFirst.mapNotNull { it.worn }
            return WearStats(
                category = newest.category,
                model = newest.productName,
                count = newestFirst.size,
                average = worn.average(),
                shortest = worn.minOrNull(),
                longest = worn.maxOrNull(),
                plannedWear = Duration.ofHours(newest.wearHours.toLong()),
                fellOff = newestFirst.count { it.outcome == Outcome.DISLODGED },
                failed = newestFirst.count { it.outcome == Outcome.FAILED },
                averageToProblem = newestFirst.filter { it.hadProblem }.mapNotNull { it.worn }.average(),
                withReaction = newestFirst.count { it.id in reactionIds },
                sites = newestFirst.groupBy { it.site }
                    .map { (site, here) ->
                        SiteStats(site, here.size, here.mapNotNull { it.worn }.average(), here.count { it.hadProblem })
                    }
                    .sortedWith(compareByDescending<SiteStats> { it.count }.thenBy { it.site.ordinal }),
            )
        }

        private val Placement.productName: String get() = model.trim().ifEmpty { category.plLabel }
        private val Placement.hadProblem: Boolean get() = outcome == Outcome.DISLODGED || outcome == Outcome.FAILED

        /** Null when removal is logged before application (a typo): it must not skew the average. */
        private val Placement.worn: Duration?
            get() = removedAt?.let { Duration.between(appliedAt, it) }?.takeIf { !it.isNegative }

        private fun List<Duration>.average(): Duration? =
            if (isEmpty()) null else Duration.ofMillis(sumOf { it.toMillis() } / size)
    }
}

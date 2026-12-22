package pl.medlog.data.model

import java.time.Duration
import java.time.Instant

/** How far back the statistics look, by the day a set/sensor came off. */
enum class StatsPeriod(val plLabel: String, val days: Long?) {
    ALL("Wszystko", null),
    LAST_90("Ostatnie 90 dni", 90),
}

/**
 * How long one product really lasts. Only finished placements count: one still worn would pull
 * the result down. Always derived from placements, never stored. Pure — tested in WearStatsTest.
 */
data class WearStats(
    val category: Category,
    val model: String,
    /** Finished placements. */
    val count: Int,
    /**
     * Median wear, so one set nobody closed for ten days does not skew it.
     * Null only when every entry has its times the wrong way round.
     */
    val typical: Duration?,
    val longest: Duration?,
    /** Declared wear time of the most recent one. */
    val plannedWear: Duration,
    val fellOff: Int,
    val failed: Int,
    /** Changed the usual way after at least 90% of their own declared wear time. */
    val reachedPlan: Int,
    /** Placements with at least one skin reaction logged. */
    val withReaction: Int,
    /** Most used site first. */
    val sites: List<SiteStats>,
) {
    /** Neither fell off nor failed; may still be early or late, so not called "planned" on screen. */
    val usualChange: Int get() = count - fellOff - failed

    /** With so few entries one more can change the result a lot; the screen says so. */
    val fewEntries: Boolean get() = count < FEW

    data class SiteStats(val site: BodySite, val count: Int, val problems: Int)

    companion object {
        private const val FEW = 5
        private val categories = listOf(Category.INFUSION_SET, Category.CGM_SENSOR)

        /**
         * One entry per product (sets first, then sensors; the most recently used product first),
         * because a 3-day and a 7-day set have no meaningful common wear time.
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
                typical = worn.median(),
                longest = worn.maxOrNull(),
                plannedWear = Duration.ofHours(newest.wearHours.toLong()),
                fellOff = newestFirst.count { it.outcome == Outcome.DISLODGED },
                failed = newestFirst.count { it.outcome == Outcome.FAILED },
                reachedPlan = newestFirst.count { it.reachedPlan },
                withReaction = newestFirst.count { it.id in reactionIds },
                sites = newestFirst.groupBy { it.site }
                    .map { (site, here) ->
                        SiteStats(site, here.size, here.count { it.hadProblem })
                    }
                    .sortedWith(compareByDescending<SiteStats> { it.count }.thenBy { it.site.ordinal }),
            )
        }

        private val Placement.productName: String get() = model.trim().ifEmpty { category.plLabel }
        private val Placement.hadProblem: Boolean get() = outcome == Outcome.DISLODGED || outcome == Outcome.FAILED

        private val Placement.reachedPlan: Boolean
            get() = !hadProblem && worn?.let { it.toMinutes() * 10 >= wearHours * 60L * 9 } == true

        /**
         * Null when removal is logged before application (a typo). A sensor stops by itself at its
         * declared time but usually gets closed only when the next one goes on, so it is capped there.
         */
        private val Placement.worn: Duration?
            get() {
                val logged = removedAt?.let { Duration.between(appliedAt, it) }?.takeIf { !it.isNegative } ?: return null
                val limit = Duration.ofHours(wearHours.toLong())
                return if (category == Category.CGM_SENSOR && !hadProblem) minOf(logged, limit) else logged
            }

        private fun List<Duration>.median(): Duration? {
            if (isEmpty()) return null
            val s = sorted()
            return s[(size - 1) / 2].plus(s[size / 2]).dividedBy(2)
        }
    }
}

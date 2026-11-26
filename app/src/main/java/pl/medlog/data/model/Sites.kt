package pl.medlog.data.model

/**
 * Which body sites the owner actually uses, and which one to pre-select for a new placement.
 * Pure — unit-tested in SitesTest.
 *
 * - Quick-set: leg L/R, abdomen L/R, buttock L/R.
 * - Guardian 4: arm L/R (~95% of the time), sometimes abdomen L/R.
 */
object Sites {
    private val infusionSet = listOf(
        BodySite.THIGH_LEFT, BodySite.THIGH_RIGHT,
        BodySite.ABDOMEN_LEFT, BodySite.ABDOMEN_RIGHT,
        BodySite.BUTTOCK_LEFT, BodySite.BUTTOCK_RIGHT,
    )
    private val sensor = listOf(
        BodySite.ARM_LEFT, BodySite.ARM_RIGHT,
        BodySite.ABDOMEN_LEFT, BodySite.ABDOMEN_RIGHT,
    )

    fun forCategory(category: Category): List<BodySite> = when (category) {
        Category.INFUSION_SET -> infusionSet
        Category.CGM_SENSOR -> sensor
        else -> BodySite.entries
    }

    /** Old upper/lower abdomen entries count as their side, for rotation purposes. */
    fun normalize(site: BodySite): BodySite = when (site) {
        BodySite.ABDOMEN_LEFT_UPPER, BodySite.ABDOMEN_LEFT_LOWER -> BodySite.ABDOMEN_LEFT
        BodySite.ABDOMEN_RIGHT_UPPER, BodySite.ABDOMEN_RIGHT_LOWER -> BodySite.ABDOMEN_RIGHT
        else -> site
    }

    /**
     * Pre-selected site for a new placement of [category], given all past placements.
     * - Sensor: the arm opposite to the last sensor worn on an arm (left if none yet).
     * - Infusion set: the site that has gone unused the longest (never-used first, in list order).
     * The user can always change it.
     */
    fun suggest(category: Category, history: List<Placement>): BodySite {
        val mine = history.filter { it.category == category }.sortedByDescending { it.appliedAt }
        return when (category) {
            Category.CGM_SENSOR -> when (mine.firstOrNull { it.site == BodySite.ARM_LEFT || it.site == BodySite.ARM_RIGHT }?.site) {
                BodySite.ARM_LEFT -> BodySite.ARM_RIGHT
                else -> BodySite.ARM_LEFT
            }
            Category.INFUSION_SET -> {
                val lastUse = HashMap<BodySite, java.time.Instant>()
                for (p in mine) lastUse.putIfAbsent(normalize(p.site), p.appliedAt)
                infusionSet.firstOrNull { it !in lastUse }
                    ?: infusionSet.minBy { lastUse.getValue(it) }
            }
            else -> BodySite.OTHER
        }
    }
}

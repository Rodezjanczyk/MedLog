package pl.medlog.data.model

/**
 * Body sites offered for new placements and which one to pre-select. Pure — tested in SitesTest.
 *
 * Each user picks their own sites per category in "Mój sprzęt"; the defaults below are the
 * original owner's (sets: leg / abdomen / buttock; sensors: arm, sometimes abdomen).
 */
object Sites {
    /** Display order for sets (also the tie-break order for "never used yet"). */
    val setOrder = listOf(
        BodySite.THIGH_LEFT, BodySite.THIGH_RIGHT,
        BodySite.ABDOMEN_LEFT, BodySite.ABDOMEN_RIGHT,
        BodySite.BUTTOCK_LEFT, BodySite.BUTTOCK_RIGHT,
        BodySite.ARM_LEFT, BodySite.ARM_RIGHT,
    )

    /** Display order for sensors. */
    val sensorOrder = listOf(
        BodySite.ARM_LEFT, BodySite.ARM_RIGHT,
        BodySite.ABDOMEN_LEFT, BodySite.ABDOMEN_RIGHT,
        BodySite.THIGH_LEFT, BodySite.THIGH_RIGHT,
        BodySite.BUTTOCK_LEFT, BodySite.BUTTOCK_RIGHT,
    )

    val defaultSetSites: Set<BodySite> = setOf(
        BodySite.THIGH_LEFT, BodySite.THIGH_RIGHT,
        BodySite.ABDOMEN_LEFT, BodySite.ABDOMEN_RIGHT,
        BodySite.BUTTOCK_LEFT, BodySite.BUTTOCK_RIGHT,
    )
    val defaultSensorSites: Set<BodySite> = setOf(
        BodySite.ARM_LEFT, BodySite.ARM_RIGHT,
        BodySite.ABDOMEN_LEFT, BodySite.ABDOMEN_RIGHT,
    )

    fun orderFor(category: Category): List<BodySite> =
        if (category == Category.CGM_SENSOR) sensorOrder else setOrder

    /** Sites offered for [category], in display order. An empty choice falls back to all sites. */
    fun forCategory(category: Category, chosen: Set<BodySite>): List<BodySite> {
        if (category != Category.INFUSION_SET && category != Category.CGM_SENSOR) return listOf(BodySite.OTHER)
        val order = orderFor(category)
        return order.filter { it in chosen }.ifEmpty { order }
    }

    /** Old upper/lower abdomen entries count as their side, for rotation purposes. */
    fun normalize(site: BodySite): BodySite = when (site) {
        BodySite.ABDOMEN_LEFT_UPPER, BodySite.ABDOMEN_LEFT_LOWER -> BodySite.ABDOMEN_LEFT
        BodySite.ABDOMEN_RIGHT_UPPER, BodySite.ABDOMEN_RIGHT_LOWER -> BodySite.ABDOMEN_RIGHT
        else -> site
    }

    /**
     * Pre-selected site for a new placement of [category] among [offered], given past placements.
     * - Sensor with both arms offered: the arm opposite to the last sensor worn on an arm (left if none).
     * - Otherwise: the offered site unused the longest (never-used first, in [offered] order).
     * The user can always change it.
     */
    fun suggest(category: Category, offered: List<BodySite>, history: List<Placement>): BodySite {
        if (offered.isEmpty()) return BodySite.OTHER
        val mine = history.filter { it.category == category }.sortedByDescending { it.appliedAt }
        if (category == Category.CGM_SENSOR && BodySite.ARM_LEFT in offered && BodySite.ARM_RIGHT in offered) {
            return when (mine.firstOrNull { it.site == BodySite.ARM_LEFT || it.site == BodySite.ARM_RIGHT }?.site) {
                BodySite.ARM_LEFT -> BodySite.ARM_RIGHT
                else -> BodySite.ARM_LEFT
            }
        }
        val lastUse = HashMap<BodySite, java.time.Instant>()
        for (p in mine) lastUse.putIfAbsent(normalize(p.site), p.appliedAt)
        return offered.firstOrNull { it !in lastUse } ?: offered.minBy { lastUse.getValue(it) }
    }
}

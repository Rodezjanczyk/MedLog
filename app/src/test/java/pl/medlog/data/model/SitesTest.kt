package pl.medlog.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.Instant

class SitesTest {
    private val sensorSites = Sites.forCategory(Category.CGM_SENSOR, Sites.defaultSensorSites)
    private val setSites = Sites.forCategory(Category.INFUSION_SET, Sites.defaultSetSites)

    private fun p(cat: Category, site: BodySite, day: Long) = Placement(
        id = "$cat-$site-$day", profileId = null, category = cat, manufacturer = "Medtronic",
        model = "x", refNumber = null, lot = null, serialNumber = null, expiryDate = null,
        site = site, appliedAt = Instant.parse("2026-11-01T08:00:00Z").plusSeconds(day * 86_400),
        wearHours = 72, warnBeforeHours = 12, removedAt = null, outcome = null,
        barcodeRaw = null, note = null,
    )

    @Test fun sensorSitesAreArmsAndAbdomen() {
        assertEquals(
            listOf(BodySite.ARM_LEFT, BodySite.ARM_RIGHT, BodySite.ABDOMEN_LEFT, BodySite.ABDOMEN_RIGHT),
            Sites.forCategory(Category.CGM_SENSOR, Sites.defaultSensorSites),
        )
    }

    @Test fun setSitesHaveNoArmsAndNoUpperLowerAbdomen() {
        val s = Sites.forCategory(Category.INFUSION_SET, Sites.defaultSetSites)
        assertEquals(6, s.size)
        assertFalse(BodySite.ARM_LEFT in s)
        assertFalse(BodySite.ABDOMEN_LEFT_UPPER in s)
    }

    @Test fun firstSensorGoesOnLeftArm() {
        assertEquals(BodySite.ARM_LEFT, Sites.suggest(Category.CGM_SENSOR, sensorSites, emptyList()))
    }

    @Test fun sensorAlternatesArmsIgnoringAbdomen() {
        val h = listOf(
            p(Category.CGM_SENSOR, BodySite.ARM_LEFT, 0),
            p(Category.CGM_SENSOR, BodySite.ABDOMEN_RIGHT, 7),
            p(Category.INFUSION_SET, BodySite.THIGH_LEFT, 8),
        )
        assertEquals(BodySite.ARM_RIGHT, Sites.suggest(Category.CGM_SENSOR, sensorSites, h))
        assertEquals(BodySite.ARM_LEFT, Sites.suggest(Category.CGM_SENSOR, sensorSites, h + p(Category.CGM_SENSOR, BodySite.ARM_RIGHT, 14)))
    }

    @Test fun setPicksNeverUsedSiteFirst() {
        val h = listOf(p(Category.INFUSION_SET, BodySite.THIGH_LEFT, 0))
        assertEquals(BodySite.THIGH_RIGHT, Sites.suggest(Category.INFUSION_SET, setSites, h))
    }

    @Test fun setPicksLeastRecentlyUsedOnceAllUsed() {
        val order = Sites.forCategory(Category.INFUSION_SET, Sites.defaultSetSites)
        // Used in reverse list order, so the last one in the list is the oldest.
        val h = order.reversed().mapIndexed { i, s -> p(Category.INFUSION_SET, s, i * 3L) }
        assertEquals(BodySite.BUTTOCK_RIGHT, Sites.suggest(Category.INFUSION_SET, setSites, h))
    }

    @Test fun legacyAbdomenCountsAsItsSide() {
        val h = Sites.forCategory(Category.INFUSION_SET, Sites.defaultSetSites).filter { it != BodySite.ABDOMEN_LEFT }
            .mapIndexed { i, s -> p(Category.INFUSION_SET, s, 10L + i) } +
            p(Category.INFUSION_SET, BodySite.ABDOMEN_LEFT_LOWER, 1)
        assertEquals(BodySite.ABDOMEN_LEFT, Sites.suggest(Category.INFUSION_SET, setSites, h))
    }

    @Test fun sensorWithoutBothArmsUsesLeastRecentlyUsed() {
        val offered = Sites.forCategory(Category.CGM_SENSOR, setOf(BodySite.ABDOMEN_LEFT, BodySite.ABDOMEN_RIGHT))
        val h = listOf(p(Category.CGM_SENSOR, BodySite.ABDOMEN_LEFT, 0))
        assertEquals(BodySite.ABDOMEN_RIGHT, Sites.suggest(Category.CGM_SENSOR, offered, h))
    }

    @Test fun emptyChoiceFallsBackToAllSites() {
        assertEquals(8, Sites.forCategory(Category.INFUSION_SET, emptySet()).size)
    }

    @Test fun ownerDefaultsUnchanged() {
        assertEquals(
            listOf(BodySite.THIGH_LEFT, BodySite.THIGH_RIGHT, BodySite.ABDOMEN_LEFT, BodySite.ABDOMEN_RIGHT,
                BodySite.BUTTOCK_LEFT, BodySite.BUTTOCK_RIGHT),
            Sites.forCategory(Category.INFUSION_SET, Sites.defaultSetSites),
        )
    }
}

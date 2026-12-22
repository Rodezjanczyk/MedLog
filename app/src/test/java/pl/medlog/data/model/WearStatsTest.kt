package pl.medlog.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.medlog.report.ReportFixtures
import java.time.Duration
import java.time.Instant

class WearStatsTest {
    private val now = Instant.parse("2026-12-22T12:00:00Z")
    private val start = Instant.parse("2026-12-01T08:00:00Z")

    private fun sensor(
        id: String,
        hours: Long?,
        outcome: Outcome = Outcome.SCHEDULED,
        applied: Instant = start,
        site: BodySite = BodySite.ARM_LEFT,
    ) = ReportFixtures.sensor(
        removedAt = hours?.let { applied.plus(Duration.ofHours(it)) },
        outcome = outcome.takeIf { hours != null },
    ).copy(id = id, appliedAt = applied, site = site)

    private fun set(id: String, hours: Long?, outcome: Outcome = Outcome.SCHEDULED, applied: Instant = start) =
        sensor(id, hours, outcome, applied, BodySite.ABDOMEN_LEFT)
            .copy(category = Category.INFUSION_SET, model = "MiniMed Quick-set", wearHours = 72)

    private fun stats(
        vararg p: Placement,
        reactions: Set<String> = emptySet(),
        period: StatsPeriod = StatsPeriod.ALL,
    ) = WearStats.of(p.toList(), reactions, period, now)

    private fun h(hours: Long) = Duration.ofHours(hours)

    @Test fun typicalIsTheMedian() {
        assertEquals(h(71), stats(set("a", 70), set("b", 72)).single().typical)
        // One never closed on time does not move it.
        assertEquals(h(72), stats(set("a", 70), set("b", 72), set("forgotten", 260)).single().typical)
    }

    @Test fun longestAndPlan() {
        val s = stats(sensor("a", 168), sensor("b", 160), sensor("c", 50, Outcome.DISLODGED)).single()
        assertEquals(h(168), s.longest)
        assertEquals(h(168), s.plannedWear)
        assertEquals(3, s.count)
    }

    @Test fun stillWorn_doesNotCount() {
        assertEquals(1, stats(sensor("a", 168), sensor("b", null)).single().count)
        assertTrue(stats(sensor("b", null)).isEmpty())
        assertTrue(stats().isEmpty())
    }

    @Test fun sensorClosedLate_isCappedAtItsLimit_setIsNot() {
        val s = stats(sensor("late", 216), set("late set", 100))
        assertEquals(h(100), s[0].longest)
        assertEquals(h(168), s[1].longest)
        assertEquals(h(168), s[1].typical)
    }

    @Test fun reachedPlan_usualChangeAfter90PercentOfOwnWearTime() {
        // 90% of 72 h = 64.8 h
        assertEquals(1, stats(set("a", 65), set("b", 64), set("c", 72, Outcome.FAILED)).single().reachedPlan)
        assertEquals(1, stats(set("a", 72), set("b", 72).copy(wearHours = 168)).single().reachedPlan)
    }

    @Test fun howTheyEnded() {
        val s = stats(
            sensor("a", 168), sensor("b", 20, Outcome.DISLODGED), sensor("c", 40, Outcome.FAILED), sensor("d", 168),
        ).single()
        assertEquals(2, s.usualChange)
        assertEquals(1, s.fellOff)
        assertEquals(1, s.failed)
    }

    @Test fun setsFirst_eachProductSeparately_newestProductFirst() {
        val later = start.plus(Duration.ofDays(10))
        val s = stats(
            sensor("s", 168),
            set("old", 70),
            set("ext", 160, applied = later).copy(model = "MiniMed Extended", wearHours = 168),
        )
        assertEquals(listOf("MiniMed Extended", "MiniMed Quick-set", "Guardian 4 Sensor"), s.map { it.model })
        assertEquals(h(70), s[1].typical)
    }

    @Test fun sameNameWithOtherCaseOrSpaces_isOneProduct() {
        assertEquals(2, stats(set("a", 70), set("b", 72).copy(model = " minimed quick-set ")).single().count)
    }

    @Test fun noModel_showsTheCategory() {
        assertEquals("Wkłucie", stats(set("a", 70).copy(model = " ")).single().model)
    }

    @Test fun reservoirsAreLeftOut() {
        assertTrue(stats(set("r", 70).copy(category = Category.RESERVOIR)).isEmpty())
    }

    @Test fun period_countsByRemovalTime() {
        val removed91DaysAgo = sensor("old", 168, applied = now.minus(Duration.ofDays(98)))
        val removed89DaysAgo = sensor("new", 168, applied = now.minus(Duration.ofDays(96)))
        val exactly90 = sensor("edge", 168, applied = now.minus(Duration.ofDays(97)))
        val all = arrayOf(removed91DaysAgo, removed89DaysAgo, exactly90)
        assertEquals(2, stats(*all, period = StatsPeriod.LAST_90).single().count)
        assertEquals(3, stats(*all, period = StatsPeriod.ALL).single().count)
    }

    @Test fun removedBeforeApplied_isCountedButItsTimeIsNot() {
        val s = stats(sensor("a", 100), sensor("typo", -5)).single()
        assertEquals(2, s.count)
        assertEquals(h(100), s.typical)
        assertNull(stats(sensor("typo", -5)).single().typical)
    }

    @Test fun reactions_onlyOfFinishedOnesOfThisProduct() {
        val s = stats(sensor("a", 168), sensor("b", 168), set("s", 70), sensor("on", null), reactions = setOf("a", "on"))
        assertEquals(0, s[0].withReaction)
        assertEquals(1, s[1].withReaction)
    }

    @Test fun sites_mostUsedFirst_withProblems() {
        val sites = stats(
            sensor("a", 100, site = BodySite.ARM_LEFT),
            sensor("b", 160, site = BodySite.ARM_RIGHT),
            sensor("c", 20, Outcome.DISLODGED, site = BodySite.ARM_RIGHT),
        ).single().sites
        assertEquals(
            listOf(
                WearStats.SiteStats(BodySite.ARM_RIGHT, 2, 1),
                WearStats.SiteStats(BodySite.ARM_LEFT, 1, 0),
            ),
            sites,
        )
    }

    @Test fun fewEntries_untilFive() {
        assertTrue(stats(*Array(4) { sensor("$it", 168) }).single().fewEntries)
        assertFalse(stats(*Array(5) { sensor("$it", 168) }).single().fewEntries)
    }
}

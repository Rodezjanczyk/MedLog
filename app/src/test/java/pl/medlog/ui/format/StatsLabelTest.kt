package pl.medlog.ui.format

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.medlog.data.model.BodySite
import pl.medlog.data.model.WearStats.SiteStats
import java.time.Duration

class StatsLabelTest {
    @Test fun share() {
        assertEquals("2 (14%)", countWithShare(2, 14))
        assertEquals("14 (100%)", countWithShare(14, 14))
        assertEquals("0", countWithShare(0, 14))
        assertEquals("0", countWithShare(0, 0))
    }

    @Test fun site() {
        assertEquals("1 raz, średnio 3 dni", siteStatsLabel(SiteStats(BodySite.ARM_LEFT, 1, Duration.ofHours(72), 0)))
        assertEquals(
            "5 razy, średnio 2 dni 20 godz, problemy: 1",
            siteStatsLabel(SiteStats(BodySite.ARM_LEFT, 5, Duration.ofHours(68), 1)),
        )
        assertEquals("2 razy", siteStatsLabel(SiteStats(BodySite.ARM_LEFT, 2, null, 0)))
    }
}

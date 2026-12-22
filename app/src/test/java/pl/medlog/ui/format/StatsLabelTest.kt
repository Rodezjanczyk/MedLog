package pl.medlog.ui.format

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.medlog.data.model.BodySite
import pl.medlog.data.model.WearStats.SiteStats

class StatsLabelTest {
    @Test fun site() {
        assertEquals("1 raz", siteStatsLabel(SiteStats(BodySite.ARM_LEFT, 1, 0)))
        assertEquals("5 razy, problemy: 1", siteStatsLabel(SiteStats(BodySite.ARM_LEFT, 5, 1)))
    }
}

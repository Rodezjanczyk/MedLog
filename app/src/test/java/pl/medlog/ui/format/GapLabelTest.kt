package pl.medlog.ui.format

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class GapLabelTest {
    private val warsaw = ZoneId.of("Europe/Warsaw")
    private val since = Instant.parse("2026-12-16T13:05:00Z") // 14:05 in Warsaw

    @Test fun today_showsOnlyTheHour() {
        assertEquals(
            "Bez sensora od 14:05 (2 godz 10 min)",
            sensorGapLabel(since, Instant.parse("2026-12-16T15:15:00Z"), warsaw),
        )
    }

    @Test fun sinceYesterday_showsTheDateToo() {
        assertEquals(
            "Bez sensora od 16 gru 2026, 14:05 (18 godz)",
            sensorGapLabel(since, Instant.parse("2026-12-17T07:15:00Z"), warsaw),
        )
    }

    @Test fun neverNegative() {
        assertEquals("Bez sensora od 14:05 (0 min)", sensorGapLabel(since, since.minusSeconds(600), warsaw))
    }

    @Test fun infusionSet() {
        assertEquals(
            "Bez wkłucia od 14:05 (2 godz 10 min)",
            gapLabel(pl.medlog.data.model.Category.INFUSION_SET, since, Instant.parse("2026-12-16T15:15:00Z"), warsaw),
        )
        assertEquals(
            "Bez wkłucia od 16 gru 2026, 14:05 (18 godz)",
            gapLabel(pl.medlog.data.model.Category.INFUSION_SET, since, Instant.parse("2026-12-17T07:15:00Z"), warsaw),
        )
    }
}

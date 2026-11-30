package pl.medlog.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class PickerDatesTest {
    private val warsaw = ZoneId.of("Europe/Warsaw")

    @Test fun justAfterMidnightKeepsTheLocalDay() {
        // 00:30 in Warsaw (winter) = 23:30 UTC the day before: the picker must still show the 30th.
        val applied = Instant.parse("2026-11-29T23:30:00Z")
        val local = applied.atZone(warsaw).toLocalDate()
        assertEquals(LocalDate.of(2026, 11, 30), local)
        assertEquals(local, PickerDates.fromPickerMillis(PickerDates.toPickerMillis(local)))
    }

    @Test fun summerTimeToo() {
        val applied = Instant.parse("2026-07-14T22:15:00Z") // 00:15 CEST on 15 July
        val local = applied.atZone(warsaw).toLocalDate()
        assertEquals(LocalDate.of(2026, 7, 15), PickerDates.fromPickerMillis(PickerDates.toPickerMillis(local)))
    }
}

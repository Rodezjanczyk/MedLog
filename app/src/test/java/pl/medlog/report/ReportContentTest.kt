package pl.medlog.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.medlog.data.model.PhotoKind
import java.time.Duration

class ReportContentTest {

    private fun claim(photos: List<ReportPhoto> = emptyList(), lot: String? = "HG9PQLL") = WarrantyClaim.build(
        ReportFixtures.sensor().copy(lot = lot), ReportFixtures.failureTimeline, ReportFixtures.settings,
        photos, ReportFixtures.now,
    )

    private fun ReportContent.value(label: String): String? =
        sections.flatMap { it.rows }.firstOrNull { it.label == label }?.value

    @Test
    fun specExample_rows() {
        val c = ReportContent.from(claim(), ReportFixtures.zone)
        assertEquals("ZGŁOSZENIE REKLAMACYJNE", c.title)
        assertEquals("Wygenerowano: 2026-09-08 10:00", c.subtitle)
        assertEquals("Jan Kowalski", c.value("Pacjent"))
        assertEquals("NG1234567H", c.value("SN pompy"))
        assertEquals("Medtronic Guardian 4 Sensor", c.value("Model"))
        assertEquals("MMT-7040", c.value("REF"))
        assertEquals("HG9PQLL", c.value("LOT"))
        assertEquals("2027-07-29", c.value("Data ważności"))
        assertEquals("2026-09-05 08:20", c.value("Założono"))
        assertEquals("Ramię — lewe", c.value("Miejsce założenia"))
        assertEquals("2026-09-07 14:10", c.value("Awaria"))
        assertEquals("2 dni 5 h 50 min z deklarowanych 7 dni (32%)", c.value("Czas noszenia do awarii"))
        assertEquals("4 dni 18 h 10 min", c.value("Krócej niż deklarowano o"))
        assertEquals("Brak odczytów od 3 h", c.value("Objaw"))
        assertEquals("SENSOR UPDATING", c.value("Komunikat urządzenia"))
        // Sensors have no SN on the box: the row is left out rather than shown empty.
        assertEquals(null, c.value("SN"))
    }

    @Test
    fun missingLot_isShownAsDash_notDropped() {
        val c = ReportContent.from(claim(lot = null), ReportFixtures.zone)
        assertEquals("—", c.value("LOT"))
    }

    @Test
    fun plainText_containsPolishTextAndAttachmentNames() {
        val photos = listOf(
            ReportPhoto("a", PhotoKind.BOX, ReportFixtures.applied),
            ReportPhoto("b", PhotoKind.ERROR_SCREEN, ReportFixtures.failedAt),
            ReportPhoto("c", PhotoKind.SITE, null),
        )
        val c = ReportContent.from(claim(photos), ReportFixtures.zone)
        assertEquals(
            listOf("01-opakowanie-etykieta.jpg", "02-ekran-bledu.jpg", "03-miejsce-wklucia.jpg"),
            c.attachments.map { it.fileName },
        )
        assertEquals("Zdjęcie 2: Ekran błędu, dodane 2026-09-07 14:10", c.attachments[1].caption)
        assertEquals("Zdjęcie 3: Miejsce wkłucia", c.attachments[2].caption)

        val text = c.toPlainText()
        assertTrue(text.startsWith("ZGŁOSZENIE REKLAMACYJNE\n"))
        assertTrue(text.contains("Czas noszenia do awarii: 2 dni 5 h 50 min z deklarowanych 7 dni (32%)"))
        assertTrue(text.contains("  2026-09-06 20:00 — Kalibracja odrzucona"))
        assertTrue(text.contains("02-ekran-bledu.jpg — Zdjęcie 2: Ekran błędu"))
    }

    @Test
    fun noPhotos_noAttachmentSection() {
        val text = ReportContent.from(claim(), ReportFixtures.zone).toPlainText()
        assertFalse(text.contains("ZAŁĄCZNIKI"))
    }

    @Test
    fun pdfFileName_isAsciiAndDatedByFailure() {
        assertEquals(
            "reklamacja-guardian-4-sensor-hg9pqll-2026-09-07.pdf",
            ReportContent.pdfFileName(claim(), ReportFixtures.zone),
        )
        assertEquals(
            "reklamacja-guardian-4-sensor-2026-09-07.pdf",
            ReportContent.pdfFileName(claim(lot = null), ReportFixtures.zone),
        )
    }

    @Test
    fun durationsAndSlugs() {
        assertEquals("0 min", formatDuration(Duration.ZERO))
        assertEquals("45 min", formatDuration(Duration.ofMinutes(45)))
        assertEquals("1 dzień", formatDuration(Duration.ofDays(1)))
        assertEquals("1 dzień 1 h", formatDuration(Duration.ofHours(25)))
        assertEquals("7 dni", formatDeclared(168))
        assertEquals("3 dni", formatDeclared(72))
        assertEquals("1 dzień", formatDeclared(24))
        assertEquals("36 h", formatDeclared(36))
        assertEquals("zolta-lodz-sl", slug("Żółta łódź — ŚŁ"))
    }
}

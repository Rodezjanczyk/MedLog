package pl.medlog.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.medlog.data.model.EventType
import pl.medlog.data.model.Outcome
import pl.medlog.data.model.PhotoKind
import pl.medlog.report.ReportFixtures.entry
import java.time.Duration
import java.time.Instant

class WarrantyClaimTest {

    @Test
    fun failure_wearTimeAndShortfallAgainstDeclared() {
        val claim = WarrantyClaim.build(
            ReportFixtures.sensor(), ReportFixtures.failureTimeline, ReportFixtures.settings,
            emptyList(), ReportFixtures.now,
        )
        assertEquals(Outcome.FAILED, claim.endOutcome)
        assertEquals(ReportFixtures.failedAt, claim.endAt)
        assertEquals(Duration.ofDays(2).plusHours(5).plusMinutes(50), claim.worn)
        assertEquals(Duration.ofDays(4).plusHours(18).plusMinutes(10), claim.shortfall)
        assertEquals("Brak odczytów od 3 h", claim.symptom)
        assertEquals("SENSOR UPDATING", claim.deviceMessage)
        assertEquals("Sensor odklejony na brzegu", claim.failureNote)
        // Photo / applied entries are not "przebieg"; the free note is.
        assertEquals(listOf("Kalibracja odrzucona"), claim.progress.map { it.text })
    }

    @Test
    fun failureWinsOverLaterScheduledRemoval() {
        val timeline = ReportFixtures.failureTimeline + entry(
            "e5", Instant.parse("2026-09-07T13:00:00Z"), EventType.PLACEMENT_REMOVED, outcome = Outcome.SCHEDULED,
        )
        val claim = WarrantyClaim.build(
            ReportFixtures.sensor(), timeline, ReportFixtures.settings, emptyList(), ReportFixtures.now,
        )
        assertEquals(Outcome.FAILED, claim.endOutcome)
        assertEquals(ReportFixtures.failedAt, claim.endAt)
    }

    @Test
    fun stillWorn_countsUntilNowAndHasNoShortfall() {
        val claim = WarrantyClaim.build(
            ReportFixtures.sensor(removedAt = null, outcome = null),
            ReportFixtures.failureTimeline.take(2), ReportFixtures.settings, emptyList(), ReportFixtures.now,
        )
        assertNull(claim.endOutcome)
        assertNull(claim.endAt)
        assertEquals(Duration.between(ReportFixtures.applied, ReportFixtures.now), claim.worn)
        assertNull(claim.shortfall)
    }

    @Test
    fun dislodged_usesItsOwnNoteAndTime() {
        val at = Instant.parse("2026-09-06T10:00:00Z")
        val claim = WarrantyClaim.build(
            ReportFixtures.sensor(removedAt = at, outcome = Outcome.DISLODGED),
            listOf(
                entry("e1", ReportFixtures.applied, EventType.PLACEMENT_APPLIED),
                entry("e2", at, EventType.PLACEMENT_DISLODGED, note = "Pod prysznicem", outcome = Outcome.DISLODGED),
            ),
            ReportFixtures.settings, emptyList(), ReportFixtures.now,
        )
        assertEquals(Outcome.DISLODGED, claim.endOutcome)
        assertEquals(at, claim.endAt)
        assertEquals("Pod prysznicem", claim.failureNote)
        assertNull(claim.symptom)
        assertEquals(emptyList<WarrantyClaim.ProgressEntry>(), claim.progress)
    }

    @Test
    fun dislodgedThenReplacedLater_wearEndsWhenItFell() {
        // Fell off on 6 Sep 10:00, logged (and replaced) only the next day.
        val fell = Instant.parse("2026-09-06T10:00:00Z")
        val replaced = Instant.parse("2026-09-07T12:00:00Z")
        val claim = WarrantyClaim.build(
            ReportFixtures.sensor(removedAt = fell, outcome = Outcome.DISLODGED),
            listOf(
                entry("e1", ReportFixtures.applied, EventType.PLACEMENT_APPLIED),
                entry("e2", replaced, EventType.PLACEMENT_REMOVED, outcome = Outcome.SCHEDULED),
                entry("e3", fell, EventType.PLACEMENT_DISLODGED, outcome = Outcome.DISLODGED),
            ),
            ReportFixtures.settings, emptyList(), ReportFixtures.now,
        )
        assertEquals(fell, claim.endAt)
        assertEquals(Duration.between(ReportFixtures.applied, fell), claim.worn)
    }

    @Test
    fun photos_dedupedAndOrderedBoxErrorSiteOther() {
        val t = { h: Long -> ReportFixtures.applied.plusSeconds(h * 3600) }
        val claim = WarrantyClaim.build(
            ReportFixtures.sensor(), ReportFixtures.failureTimeline, ReportFixtures.settings,
            listOf(
                ReportPhoto("other", PhotoKind.OTHER, t(1)),
                ReportPhoto("site", PhotoKind.SITE, t(50)),
                ReportPhoto("err2", PhotoKind.ERROR_SCREEN, t(52)),
                ReportPhoto("err1", PhotoKind.ERROR_SCREEN, t(51)),
                ReportPhoto("box", PhotoKind.BOX, t(0)),
                ReportPhoto("box", PhotoKind.BOX, t(0)),
            ),
            ReportFixtures.now,
        )
        assertEquals(listOf("box", "err1", "err2", "site", "other"), claim.photos.map { it.hash })
    }

    @Test
    fun blankSettingsBecomeNull() {
        val claim = WarrantyClaim.build(
            ReportFixtures.sensor(), ReportFixtures.failureTimeline,
            ReportFixtures.settings.copy(patientName = "  ", pumpSerial = ""), emptyList(), ReportFixtures.now,
        )
        assertNull(claim.patientName)
        assertNull(claim.pumpSerial)
        assertEquals("MiniMed 780G", claim.pumpModel)
    }

    @Test
    fun photoKind_unknownAndLegacyKeysReadAsOther() {
        assertEquals(PhotoKind.OTHER, PhotoKind.fromKey("attachment"))
        assertEquals(PhotoKind.OTHER, PhotoKind.fromKey(null))
        assertEquals(PhotoKind.OTHER, PhotoKind.fromKey("from_a_newer_version"))
        assertEquals(PhotoKind.ERROR_SCREEN, PhotoKind.fromKey("error_screen"))
    }
}

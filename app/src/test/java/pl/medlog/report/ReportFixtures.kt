package pl.medlog.report

import pl.medlog.data.model.BodySite
import pl.medlog.data.model.Category
import pl.medlog.data.model.EventType
import pl.medlog.data.model.Outcome
import pl.medlog.data.model.Placement
import pl.medlog.data.model.TimelineEntry
import pl.medlog.data.settings.MedlogSettings
import java.time.Instant
import java.time.ZoneId

/** The SPEC §9 example: Guardian 4 applied 2026-09-05 08:20 (Warsaw), failed 2026-09-07 14:10. */
object ReportFixtures {
    val zone: ZoneId = ZoneId.of("Europe/Warsaw")
    val applied: Instant = Instant.parse("2026-09-05T06:20:00Z")
    val failedAt: Instant = Instant.parse("2026-09-07T12:10:00Z")
    val now: Instant = Instant.parse("2026-09-08T08:00:00Z")

    val settings = MedlogSettings(patientName = "Jan Kowalski", pumpModel = "MiniMed 780G", pumpSerial = "NG1234567H")

    fun sensor(removedAt: Instant? = failedAt, outcome: Outcome? = Outcome.FAILED) = Placement(
        id = "p1",
        profileId = "guardian4",
        category = Category.CGM_SENSOR,
        manufacturer = "Medtronic",
        model = "Guardian 4 Sensor",
        refNumber = "MMT-7040",
        lot = "HG9PQLL",
        serialNumber = null,
        expiryDate = "2027-07-29",
        site = BodySite.ARM_LEFT,
        appliedAt = applied,
        wearHours = 168,
        warnBeforeHours = 12,
        removedAt = removedAt,
        outcome = outcome,
        barcodeRaw = null,
        note = null,
    )

    fun entry(
        id: String,
        at: Instant,
        type: EventType,
        note: String? = null,
        symptom: String? = null,
        deviceMessage: String? = null,
        outcome: Outcome? = null,
    ) = TimelineEntry(id, "p1", at, type, note, symptom, deviceMessage, outcome)

    val failureTimeline = listOf(
        entry("e1", applied, EventType.PLACEMENT_APPLIED),
        entry("e2", Instant.parse("2026-09-06T18:00:00Z"), EventType.PLACEMENT_NOTE, note = "Kalibracja odrzucona"),
        entry("e3", Instant.parse("2026-09-06T19:00:00Z"), EventType.PLACEMENT_PHOTO_ADDED, note = "error_screen"),
        entry(
            "e4", failedAt, EventType.PLACEMENT_FAILED,
            note = "Sensor odklejony na brzegu", symptom = "Brak odczytów od 3 h",
            deviceMessage = "SENSOR UPDATING", outcome = Outcome.FAILED,
        ),
    )
}

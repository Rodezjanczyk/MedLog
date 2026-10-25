package pl.medlog.report

import pl.medlog.data.model.BodySite
import pl.medlog.data.model.Category
import pl.medlog.data.model.EventType
import pl.medlog.data.model.Outcome
import pl.medlog.data.model.PhotoKind
import pl.medlog.data.model.Placement
import pl.medlog.data.model.TimelineEntry
import pl.medlog.data.settings.MedlogSettings
import java.time.Duration
import java.time.Instant

/** A photo to attach to the claim. [addedAt] is when it was attached to the placement. */
data class ReportPhoto(val hash: String, val kind: PhotoKind, val addedAt: Instant?)

/**
 * Everything a warranty claim says, already decided (which event ended the placement,
 * how long it was worn, which notes count as "przebieg"). Pure data: both the text
 * version and the PDF are rendered from this via [ReportContent].
 */
data class WarrantyClaim(
    val generatedAt: Instant,
    val patientName: String?,
    val pumpModel: String?,
    val pumpSerial: String?,
    val category: Category,
    val manufacturer: String?,
    val model: String,
    val refNumber: String?,
    val lot: String?,
    val serialNumber: String?,
    val expiryDate: String?,
    val site: BodySite,
    val appliedAt: Instant,
    val appliedNote: String?,
    /** FAILED / DISLODGED / SCHEDULED, or null while the placement is still on the body. */
    val endOutcome: Outcome?,
    val endAt: Instant?,
    /** Applied → end, or applied → [generatedAt] while still worn. */
    val worn: Duration,
    val declaredWearHours: Int,
    val symptom: String?,
    val deviceMessage: String?,
    val failureNote: String?,
    val progress: List<ProgressEntry>,
    val photos: List<ReportPhoto>,
) {
    data class ProgressEntry(val at: Instant, val text: String)

    val shortfall: Duration?
        get() = Duration.ofHours(declaredWearHours.toLong()).minus(worn)
            .takeIf { endOutcome == Outcome.FAILED || endOutcome == Outcome.DISLODGED }
            ?.takeIf { !it.isNegative && !it.isZero }

    companion object {
        fun build(
            placement: Placement,
            timeline: List<TimelineEntry>,
            settings: MedlogSettings,
            photos: List<ReportPhoto>,
            now: Instant,
        ): WarrantyClaim {
            val ordered = timeline.sortedBy { it.at }
            // The claim is about the first thing that went wrong; a planned removal only
            // counts when nothing failed.
            val end = ordered.firstOrNull { it.outcome == Outcome.FAILED }
                ?: ordered.firstOrNull { it.outcome == Outcome.DISLODGED }
                ?: ordered.firstOrNull { it.outcome == Outcome.SCHEDULED }
            val endOutcome = end?.outcome ?: placement.outcome?.takeIf { placement.removedAt != null }
            val endAt = end?.at ?: placement.removedAt
            val wornUntil = endAt ?: now
            val failure = ordered.firstOrNull { it.outcome == Outcome.FAILED }

            val progress = ordered.mapNotNull { e ->
                when (e.type) {
                    EventType.PLACEMENT_NOTE -> e.note
                    EventType.PLACEMENT_SITE_REACTION ->
                        listOfNotNull("Odczyn w miejscu wkłucia", e.symptom, e.note).joinToString(": ")
                    EventType.PLACEMENT_DISLODGED ->
                        if (end?.id == e.id) null
                        else listOfNotNull("Wypadło / odkleiło się", e.note).joinToString(": ")
                    else -> null
                }?.let { WarrantyClaim.ProgressEntry(e.at, it) }
            }

            return WarrantyClaim(
                generatedAt = now,
                patientName = settings.patientName.trimToNull(),
                pumpModel = settings.pumpModel.trimToNull(),
                pumpSerial = settings.pumpSerial.trimToNull(),
                category = placement.category,
                manufacturer = placement.manufacturer.trimToNull(),
                model = placement.model.ifBlank { placement.category.plLabel },
                refNumber = placement.refNumber?.trimToNull(),
                lot = placement.lot?.trimToNull(),
                serialNumber = placement.serialNumber?.trimToNull(),
                expiryDate = placement.expiryDate?.trimToNull(),
                site = placement.site,
                appliedAt = placement.appliedAt,
                appliedNote = placement.note?.trimToNull(),
                endOutcome = endOutcome,
                endAt = endAt,
                worn = Duration.between(placement.appliedAt, wornUntil).let { if (it.isNegative) Duration.ZERO else it },
                declaredWearHours = placement.wearHours,
                symptom = failure?.symptom?.trimToNull(),
                deviceMessage = failure?.deviceMessage?.trimToNull(),
                failureNote = (if (end?.outcome == Outcome.FAILED) failure?.note else end?.note)?.trimToNull(),
                progress = progress,
                photos = photos
                    .distinctBy { it.hash }
                    .sortedWith(compareBy<ReportPhoto> { it.kind.ordinal }.thenBy { it.addedAt }),
            )
        }
    }
}

private fun String.trimToNull(): String? = trim().ifEmpty { null }

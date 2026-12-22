package pl.medlog.data.core

import pl.medlog.data.db.EventEntity
import pl.medlog.data.db.PlacementEventProjection
import pl.medlog.data.db.PlacementProjection
import pl.medlog.data.model.Category
import pl.medlog.data.model.EventType
import pl.medlog.data.model.Outcome

/**
 * Folds the ordered event log into projection rows. Pure and deterministic:
 * same events in, same tables out — which is what makes sync/import merges safe.
 * Events must already be sorted by (createdAt, id).
 */
object Projector {

    data class Result(
        val placements: List<PlacementProjection>,
        val timeline: List<PlacementEventProjection>,
    )

    private class Acc(
        var row: PlacementProjection,
        val events: MutableList<PlacementEventProjection> = mutableListOf(),
    ) {
        fun replaceLast(
            match: (PlacementEventProjection) -> Boolean,
            change: (PlacementEventProjection) -> PlacementEventProjection,
        ) {
            val i = events.indexOfLast(match)
            if (i >= 0) events[i] = change(events[i])
        }
    }

    private val CLOSING = setOf(
        EventType.PLACEMENT_REMOVED.name, EventType.PLACEMENT_FAILED.name, EventType.PLACEMENT_DISLODGED.name,
    )

    fun project(ordered: List<EventEntity>): Result {
        val acc = LinkedHashMap<String, Acc>()

        for (e in ordered) {
            val type = runCatching { EventType.parse(e.type) }.getOrNull() ?: continue
            if (e.entityType != "placement") continue
            val p = Payloads.parse(e.payloadJson)

            when (type) {
                EventType.PLACEMENT_APPLIED -> {
                    val appliedAt = p.longOr("appliedAt", e.createdAt)
                    val wearHours = p.intOr("wearHours", 72)
                    val row = PlacementProjection(
                        id = e.entityId,
                        profileId = p.strOrNull("profileId"),
                        category = Category.parse(p.strOrNull("category")).name,
                        manufacturer = p.strOrNull("manufacturer") ?: "",
                        model = p.strOrNull("model") ?: "",
                        refNumber = p.strOrNull("refNumber"),
                        lot = p.strOrNull("lot"),
                        serialNumber = p.strOrNull("serialNumber"),
                        expiryDate = p.strOrNull("expiryDate"),
                        site = p.strOrNull("site") ?: "OTHER",
                        appliedAt = appliedAt,
                        wearHours = wearHours,
                        warnBeforeHours = p.intOr("warnBeforeHours", 12),
                        plannedChangeAt = appliedAt + wearHours * 3_600_000L,
                        removedAt = null,
                        outcome = null,
                        barcodeRaw = p.strOrNull("barcodeRaw"),
                        note = p.strOrNull("note"),
                        photoHashesCsv = p.stringList("photoHashes").joinToString(",").ifEmpty { null },
                    )
                    acc[e.entityId] = Acc(row).also {
                        it.events += timeline(e, type, at = appliedAt, note = row.note)
                    }
                }

                EventType.PLACEMENT_PHOTO_ADDED -> {
                    val a = acc[e.entityId] ?: continue
                    val existing = a.row.photoHashesCsv?.split(",")?.filter { it.isNotBlank() } ?: emptyList()
                    val merged = (existing + p.stringList("photoHashes")).distinct()
                    a.row = a.row.copy(photoHashesCsv = merged.joinToString(",").ifEmpty { null })
                    a.events += timeline(e, type, at = p.longOr("at", e.createdAt), note = p.strOrNull("kind"))
                }

                EventType.PLACEMENT_EDITED -> {
                    val a = acc[e.entityId] ?: continue
                    val before = a.row
                    var r = before
                    p.strOrNull("profileId")?.let { r = r.copy(profileId = it) }
                    p.strOrNull("manufacturer")?.let { r = r.copy(manufacturer = it) }
                    p.strOrNull("model")?.let { r = r.copy(model = it) }
                    p.strOrNull("site")?.let { r = r.copy(site = it) }
                    // Optional fields: an explicit null clears the value, a missing key leaves it alone.
                    if (p.has("refNumber")) r = r.copy(refNumber = p.strOrNull("refNumber"))
                    if (p.has("lot")) r = r.copy(lot = p.strOrNull("lot"))
                    if (p.has("serialNumber")) r = r.copy(serialNumber = p.strOrNull("serialNumber"))
                    if (p.has("expiryDate")) r = r.copy(expiryDate = p.strOrNull("expiryDate"))
                    if (p.has("note")) r = r.copy(note = p.strOrNull("note"))
                    val appliedAt = p.longOr("appliedAt", r.appliedAt)
                    val wearHours = p.intOr("wearHours", r.wearHours)
                    r = r.copy(
                        appliedAt = appliedAt,
                        wearHours = wearHours,
                        plannedChangeAt = appliedAt + wearHours * 3_600_000L,
                        // Moves the end of a closed placement; never closes a worn one.
                        removedAt = r.removedAt?.let { p.longOr("removedAt", it) },
                    )
                    a.row = r
                    // The timeline (and the warranty report built from it) shows the corrected values.
                    if (r.appliedAt != before.appliedAt || r.note != before.note) {
                        a.replaceLast({ it.type == EventType.PLACEMENT_APPLIED.name }) {
                            it.copy(at = r.appliedAt, note = r.note)
                        }
                    }
                    r.removedAt?.takeIf { it != before.removedAt }?.let { end ->
                        a.replaceLast({ it.type in CLOSING && it.outcome == r.outcome }) { it.copy(at = end) }
                    }
                    a.events += timeline(e, type, note = EditDiff.encode(before, r))
                }

                EventType.PLACEMENT_REMOVED -> {
                    val a = acc[e.entityId] ?: continue
                    val at = p.longOr("at", e.createdAt)
                    a.row = a.row.copy(removedAt = at, outcome = Outcome.SCHEDULED.name)
                    a.events += timeline(e, type, at = at, note = p.strOrNull("note"),
                        outcome = Outcome.SCHEDULED)
                }

                EventType.PLACEMENT_FAILED -> {
                    val a = acc[e.entityId] ?: continue
                    val at = p.longOr("at", e.createdAt)
                    a.row = a.row.copy(removedAt = at, outcome = Outcome.FAILED.name)
                    a.events += timeline(e, type, at = at, note = p.strOrNull("note"),
                        symptom = p.strOrNull("symptom"),
                        deviceMessage = p.strOrNull("deviceMessage"),
                        outcome = Outcome.FAILED)
                }

                EventType.PLACEMENT_DISLODGED -> {
                    val a = acc[e.entityId] ?: continue
                    val at = p.longOr("at", e.createdAt)
                    a.row = a.row.copy(removedAt = at, outcome = Outcome.DISLODGED.name)
                    a.events += timeline(e, type, at = at, note = p.strOrNull("note"),
                        outcome = Outcome.DISLODGED)
                }

                EventType.PLACEMENT_SITE_REACTION -> {
                    val a = acc[e.entityId] ?: continue
                    val at = p.longOr("at", e.createdAt)
                    a.events += timeline(e, type, at = at, note = p.strOrNull("note"),
                        symptom = p.strOrNull("severity"), outcome = Outcome.REACTION)
                }

                EventType.PLACEMENT_NOTE -> {
                    val a = acc[e.entityId] ?: continue
                    val at = p.longOr("at", e.createdAt)
                    a.events += timeline(e, type, at = at, note = p.strOrNull("text"))
                }

                EventType.PROFILE_UPSERTED -> Unit // handled elsewhere
            }
        }

        return Result(
            placements = acc.values.map { it.row },
            timeline = acc.values.flatMap { it.events },
        )
    }

    private fun timeline(
        e: EventEntity,
        type: EventType,
        at: Long = e.createdAt,
        note: String? = null,
        symptom: String? = null,
        deviceMessage: String? = null,
        outcome: Outcome? = null,
    ) = PlacementEventProjection(
        id = e.id,
        placementId = e.entityId,
        at = at,
        type = type.name,
        note = note,
        symptom = symptom,
        deviceMessage = deviceMessage,
        outcome = outcome?.name,
    )
}

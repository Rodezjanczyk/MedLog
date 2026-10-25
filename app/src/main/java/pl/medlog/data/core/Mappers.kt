package pl.medlog.data.core

import pl.medlog.data.db.PlacementEventProjection
import pl.medlog.data.db.PlacementProjection
import pl.medlog.data.model.BodySite
import pl.medlog.data.model.Category
import pl.medlog.data.model.EventType
import pl.medlog.data.model.Outcome
import pl.medlog.data.model.Placement
import pl.medlog.data.model.TimelineEntry
import java.time.Instant

fun PlacementProjection.toDomain(): Placement = Placement(
    id = id,
    profileId = profileId,
    category = Category.parse(category),
    manufacturer = manufacturer,
    model = model,
    refNumber = refNumber,
    lot = lot,
    serialNumber = serialNumber,
    expiryDate = expiryDate,
    site = BodySite.parse(site),
    appliedAt = Instant.ofEpochMilli(appliedAt),
    wearHours = wearHours,
    warnBeforeHours = warnBeforeHours,
    removedAt = removedAt?.let(Instant::ofEpochMilli),
    outcome = outcome?.let { Outcome.parse(it) },
    barcodeRaw = barcodeRaw,
    note = note,
    photoHashes = photoHashesCsv?.split(",")?.filter { it.isNotBlank() } ?: emptyList(),
)

fun PlacementEventProjection.toDomain(): TimelineEntry = TimelineEntry(
    id = id,
    placementId = placementId,
    at = Instant.ofEpochMilli(at),
    type = EventType.parse(type),
    note = note,
    symptom = symptom,
    deviceMessage = deviceMessage,
    outcome = outcome?.let { Outcome.parse(it) },
)

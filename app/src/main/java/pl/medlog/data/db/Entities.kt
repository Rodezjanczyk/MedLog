package pl.medlog.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * The append-only event log — the single source of truth.
 * Everything the UI reads is projected from these rows.
 */
@Entity(
    tableName = "events",
    indices = [Index("deviceId", "deviceSeq"), Index("entityId"), Index("createdAt")],
)
data class EventEntity(
    @PrimaryKey val id: String,          // ULID, also the fold tiebreak
    val deviceId: String,
    val deviceSeq: Long,                 // 1,2,3... per device — used for sync watermarks
    val createdAt: Long,                 // epoch millis, authoring device wall clock
    val type: String,                    // EventType.name
    val entityType: String,
    val entityId: String,
    val payloadJson: String,
)

/** One row, id = 0. Stable install identity + per-device event counter. */
@Entity(tableName = "device_meta")
data class DeviceMetaEntity(
    @PrimaryKey val id: Int = 0,
    val deviceId: String,
    val lastSeq: Long,
)

/** Projection: current state of every placement. Rebuilt by folding the log. */
@Entity(tableName = "placements")
data class PlacementProjection(
    @PrimaryKey val id: String,
    val profileId: String?,
    val category: String,
    val manufacturer: String,
    val model: String,
    val refNumber: String?,
    val lot: String?,
    val serialNumber: String?,
    val expiryDate: String?,
    val site: String,
    val appliedAt: Long,
    val wearHours: Int,
    val warnBeforeHours: Int,
    val plannedChangeAt: Long,
    val removedAt: Long?,
    val outcome: String?,
    val barcodeRaw: String?,
    val note: String?,
    val photoHashesCsv: String? = null,
)

/** Projection: a placement's timeline entries. */
@Entity(
    tableName = "placement_events",
    indices = [Index("placementId")],
)
data class PlacementEventProjection(
    @PrimaryKey val id: String,
    val placementId: String,
    val at: Long,
    val type: String,
    val note: String?,
    val symptom: String?,
    val deviceMessage: String?,
    val outcome: String?,
)

package pl.medlog.sync.backup

import pl.medlog.data.settings.MedlogSettings

/**
 * One event as it travels in a backup file (and later over Nearby sync): the `events` row
 * verbatim, payload untouched. Imported events keep their original [deviceId] / [deviceSeq].
 */
data class WireEvent(
    val id: String,
    val deviceId: String,
    val deviceSeq: Long,
    val createdAt: Long,
    val type: String,
    val entityType: String,
    val entityId: String,
    val payloadJson: String,
)

/** Everything a `.medlog` file carries, apart from the photo bytes themselves. */
data class BackupContents(
    val createdAt: Long,
    val appVersionCode: Int,
    val sourceDeviceId: String,
    val events: List<WireEvent>,
    val settings: MedlogSettings?,
    /** GTIN -> profile id links learned on the source device (`GtinStore`). */
    val gtinLinks: Map<String, String>,
    /** sha256 hashes of the photos in the archive. */
    val photoHashes: Set<String>,
)

package pl.medlog.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.medlog.data.core.Payloads
import pl.medlog.data.core.Projector
import pl.medlog.data.core.Ulid
import pl.medlog.data.core.intOr
import pl.medlog.data.core.longOr
import pl.medlog.data.core.strOrNull
import pl.medlog.data.core.stringList
import pl.medlog.data.core.toDomain
import pl.medlog.data.db.DeviceMetaEntity
import pl.medlog.data.db.EventEntity
import pl.medlog.data.db.MedlogDatabase
import pl.medlog.data.model.BodySite
import pl.medlog.data.model.Category
import pl.medlog.data.model.ENTITY_PLACEMENT
import pl.medlog.data.model.EventType
import pl.medlog.data.model.PhotoKind
import pl.medlog.data.model.Placement
import pl.medlog.data.model.ProductProfile
import pl.medlog.data.model.TimelineEntry
import pl.medlog.data.seed.SeedProfiles
import pl.medlog.report.ReportPhoto
import java.security.SecureRandom
import java.time.Instant

/**
 * The one API the UI talks to. Writes go into the append-only event log; reads come
 * from projection tables that are rebuilt by folding the log after every change.
 */
class MedlogRepository(
    private val db: MedlogDatabase,
    private val onChanged: suspend () -> Unit = {},
) {
    private val events = db.eventDao()
    private val projections = db.projectionDao()
    private val writeLock = Mutex()

    private val _profiles = MutableStateFlow(SeedProfiles.defaults)
    val profiles: StateFlow<List<ProductProfile>> = _profiles.asStateFlow()

    val activePlacements: Flow<List<Placement>> =
        projections.observeActive().map { list -> list.map { it.toDomain() } }

    val allPlacements: Flow<List<Placement>> =
        projections.observeAll().map { list -> list.map { it.toDomain() } }

    val failures: Flow<List<Placement>> =
        projections.observeFailures().map { list -> list.map { it.toDomain() } }

    /** Placements with at least one skin reaction logged. */
    val reactionPlacementIds: Flow<Set<String>> =
        projections.observeReactionPlacementIds().map { it.toSet() }

    fun placementsByCategory(category: Category): Flow<List<Placement>> =
        projections.observeByCategory(category.name).map { list -> list.map { it.toDomain() } }

    fun placement(id: String): Flow<Placement?> =
        projections.observePlacement(id).map { it?.toDomain() }

    fun timeline(id: String): Flow<List<TimelineEntry>> =
        projections.observeTimeline(id).map { list -> list.map { it.toDomain() } }

    fun profilesFor(category: Category): List<ProductProfile> =
        _profiles.value.filter { it.category == category }

    fun profileById(id: String?): ProductProfile? =
        id?.let { pid -> _profiles.value.firstOrNull { it.id == pid } }

    /**
     * Photos of a placement with what they show, read straight from its events (the
     * projection keeps only hashes). Scan photos on PLACEMENT_APPLIED are the box label.
     */
    suspend fun reportPhotos(id: String): List<ReportPhoto> =
        events.forEntity(ENTITY_PLACEMENT, id).flatMap { e ->
            val type = runCatching { EventType.parse(e.type) }.getOrNull()
            val p = runCatching { Payloads.parse(e.payloadJson) }.getOrNull() ?: return@flatMap emptyList()
            val (kind, at) = when (type) {
                EventType.PLACEMENT_APPLIED -> PhotoKind.BOX to p.longOr("appliedAt", e.createdAt)
                EventType.PLACEMENT_PHOTO_ADDED -> PhotoKind.fromKey(p.strOrNull("kind")) to p.longOr("at", e.createdAt)
                else -> return@flatMap emptyList()
            }
            p.stringList("photoHashes").map { ReportPhoto(it, kind, Instant.ofEpochMilli(at)) }
        }.distinctBy { it.hash }

    suspend fun deviceId(): String = ensureDeviceId()

    // --- backup / sync ---

    suspend fun allEvents(): List<EventEntity> = events.allOrdered()

    suspend fun eventIds(): Set<String> = events.allIds().toSet()

    /**
     * Adds events from another device or a backup file, unchanged (their own id, deviceId,
     * deviceSeq). Duplicates are ignored by the primary key, so this is safe to repeat.
     * Always rebuilds and reschedules, also for an empty list (imported settings may differ).
     */
    suspend fun importEvents(imported: List<EventEntity>) {
        writeLock.withLock {
            if (imported.isNotEmpty()) db.withTransaction { events.insertAll(imported) }
            rebuildLocked()
        }
        onChanged()
    }

    /** Rebuild projections + refresh profiles from the current log. Safe to call any time. */
    suspend fun rebuild() = writeLock.withLock { rebuildLocked() }

    // --- placement commands ---

    suspend fun addPlacement(
        profile: ProductProfile?,
        category: Category,
        manufacturer: String,
        model: String,
        refNumber: String?,
        lot: String?,
        serialNumber: String?,
        expiryDate: String?,
        site: BodySite,
        appliedAt: Instant,
        wearHours: Int,
        warnBeforeHours: Int,
        note: String?,
        barcodeRaw: String? = null,
        photoHashes: List<String> = emptyList(),
    ): String {
        val id = Ulid.next()
        append(
            EventType.PLACEMENT_APPLIED, id,
            Payloads.applied(
                profileId = profile?.id,
                category = category,
                manufacturer = manufacturer,
                model = model,
                refNumber = refNumber?.trim()?.takeIf { it.isNotEmpty() },
                lot = lot?.trim()?.takeIf { it.isNotEmpty() },
                serialNumber = serialNumber?.trim()?.takeIf { it.isNotEmpty() },
                expiryDate = expiryDate?.trim()?.takeIf { it.isNotEmpty() },
                site = site,
                appliedAt = appliedAt.toEpochMilli(),
                wearHours = wearHours,
                warnBeforeHours = warnBeforeHours,
                barcodeRaw = barcodeRaw?.takeIf { it.isNotBlank() },
                note = note?.trim()?.takeIf { it.isNotEmpty() },
                photoHashes = photoHashes,
            ),
        )
        return id
    }

    suspend fun addPhotos(id: String, hashes: List<String>, kind: String? = null) {
        if (hashes.isEmpty()) return
        append(
            EventType.PLACEMENT_PHOTO_ADDED, id,
            Payloads.photoAdded(System.currentTimeMillis(), hashes, kind),
        )
    }

    suspend fun markRemoved(id: String, at: Instant, note: String?) =
        append(EventType.PLACEMENT_REMOVED, id, Payloads.removed(at.toEpochMilli(), note?.trimToNull()))

    suspend fun markFailed(id: String, at: Instant, symptom: String?, deviceMessage: String?, note: String?) =
        append(
            EventType.PLACEMENT_FAILED, id,
            Payloads.failed(at.toEpochMilli(), symptom?.trimToNull(), deviceMessage?.trimToNull(), note?.trimToNull()),
        )

    suspend fun markDislodged(id: String, at: Instant, note: String?) =
        append(EventType.PLACEMENT_DISLODGED, id, Payloads.dislodged(at.toEpochMilli(), note?.trimToNull()))

    suspend fun addSiteReaction(id: String, at: Instant, severity: String?, note: String?) =
        append(
            EventType.PLACEMENT_SITE_REACTION, id,
            Payloads.siteReaction(at.toEpochMilli(), severity?.trimToNull(), note?.trimToNull()),
        )

    suspend fun addNote(id: String, text: String, at: Instant = Instant.now()) =
        append(EventType.PLACEMENT_NOTE, id, Payloads.note(at.toEpochMilli(), text))

    /** Corrections by placement id (see PlacementEdit.changes), saved together or not at all. */
    suspend fun editPlacements(changes: Map<String, Map<String, Any?>>) {
        if (changes.isEmpty()) return
        appendAll(changes.map { (id, fields) -> NewEvent(EventType.PLACEMENT_EDITED, id, Payloads.edited(fields)) })
    }

    // --- internals ---

    private class NewEvent(val type: EventType, val entityId: String, val payloadJson: String)

    private suspend fun append(type: EventType, entityId: String, payloadJson: String) =
        appendAll(listOf(NewEvent(type, entityId, payloadJson)))

    private suspend fun appendAll(added: List<NewEvent>) {
        writeLock.withLock {
            val deviceId = ensureDeviceId()
            db.withTransaction {
                val meta = events.deviceMeta() ?: DeviceMetaEntity(0, deviceId, 0)
                var seq = meta.lastSeq
                for (e in added) {
                    seq++
                    events.insert(
                        EventEntity(
                            id = Ulid.next(),
                            deviceId = deviceId,
                            deviceSeq = seq,
                            createdAt = System.currentTimeMillis(),
                            type = e.type.name,
                            entityType = ENTITY_PLACEMENT,
                            entityId = e.entityId,
                            payloadJson = e.payloadJson,
                        ),
                    )
                }
                events.putDeviceMeta(meta.copy(deviceId = deviceId, lastSeq = seq))
            }
            rebuildLocked()
        }
        onChanged()
    }

    private suspend fun rebuildLocked() {
        val ordered = events.allOrdered()
        val result = Projector.project(ordered)
        db.withTransaction {
            projections.clearPlacements()
            projections.clearPlacementEvents()
            projections.insertPlacements(result.placements)
            projections.insertPlacementEvents(result.timeline)
        }
        _profiles.value = foldProfiles(ordered)
    }

    private fun foldProfiles(ordered: List<EventEntity>): List<ProductProfile> {
        val map = LinkedHashMap(SeedProfiles.byId)
        for (e in ordered) {
            if (e.type != EventType.PROFILE_UPSERTED.name) continue
            val p = Payloads.parse(e.payloadJson)
            val id = p.strOrNull("id") ?: continue
            map[id] = ProductProfile(
                id = id,
                category = Category.parse(p.strOrNull("category")),
                manufacturer = p.strOrNull("manufacturer") ?: "",
                model = p.strOrNull("model") ?: "",
                refNumber = p.strOrNull("refNumber") ?: "",
                wearHours = p.intOr("wearHours", 72),
                warnBeforeHours = p.intOr("warnBeforeHours", 12),
                builtIn = SeedProfiles.byId.containsKey(id),
            )
        }
        return map.values.toList()
    }

    private suspend fun ensureDeviceId(): String {
        events.deviceMeta()?.let { return it.deviceId }
        val id = buildString {
            val bytes = ByteArray(8).also { SecureRandom().nextBytes(it) }
            for (b in bytes) append("%02x".format(b))
        }
        events.putDeviceMeta(DeviceMetaEntity(0, id, 0))
        return id
    }
}

private fun String.trimToNull(): String? = trim().ifEmpty { null }

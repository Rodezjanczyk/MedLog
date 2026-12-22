package pl.medlog.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: EventEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(events: List<EventEntity>): List<Long>

    @Query("SELECT * FROM events ORDER BY createdAt ASC, id ASC")
    suspend fun allOrdered(): List<EventEntity>

    @Query("SELECT * FROM events WHERE entityType = :entityType AND entityId = :entityId ORDER BY createdAt ASC, id ASC")
    suspend fun forEntity(entityType: String, entityId: String): List<EventEntity>

    @Query("SELECT id FROM events")
    suspend fun allIds(): List<String>

    @Query("SELECT COUNT(*) FROM events")
    fun observeCount(): Flow<Int>

    @Query("SELECT COALESCE(MAX(deviceSeq), 0) FROM events WHERE deviceId = :deviceId")
    suspend fun maxSeq(deviceId: String): Long

    @Query("SELECT * FROM device_meta WHERE id = 0")
    suspend fun deviceMeta(): DeviceMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putDeviceMeta(meta: DeviceMetaEntity)
}

@Dao
interface ProjectionDao {

    @Query("DELETE FROM placements")
    suspend fun clearPlacements()

    @Query("DELETE FROM placement_events")
    suspend fun clearPlacementEvents()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlacements(rows: List<PlacementProjection>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlacementEvents(rows: List<PlacementEventProjection>)

    @Query("SELECT * FROM placements WHERE removedAt IS NULL ORDER BY plannedChangeAt ASC")
    fun observeActive(): Flow<List<PlacementProjection>>

    @Query("SELECT * FROM placements ORDER BY appliedAt DESC")
    fun observeAll(): Flow<List<PlacementProjection>>

    @Query("SELECT * FROM placements WHERE category = :category ORDER BY appliedAt DESC")
    fun observeByCategory(category: String): Flow<List<PlacementProjection>>

    @Query("SELECT * FROM placements WHERE outcome = 'FAILED' ORDER BY appliedAt DESC")
    fun observeFailures(): Flow<List<PlacementProjection>>

    @Query("SELECT * FROM placements WHERE id = :id")
    fun observePlacement(id: String): Flow<PlacementProjection?>

    @Query("SELECT * FROM placement_events WHERE placementId = :id ORDER BY at ASC")
    fun observeTimeline(id: String): Flow<List<PlacementEventProjection>>

    @Query("SELECT DISTINCT placementId FROM placement_events WHERE type = 'PLACEMENT_SITE_REACTION'")
    fun observeReactionPlacementIds(): Flow<List<String>>

    @Query("SELECT * FROM placements WHERE removedAt IS NULL")
    suspend fun activeNow(): List<PlacementProjection>
}

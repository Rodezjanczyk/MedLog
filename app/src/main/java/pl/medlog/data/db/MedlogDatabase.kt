package pl.medlog.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        EventEntity::class,
        DeviceMetaEntity::class,
        PlacementProjection::class,
        PlacementEventProjection::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class MedlogDatabase : RoomDatabase() {
    abstract fun eventDao(): EventDao
    abstract fun projectionDao(): ProjectionDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE placements ADD COLUMN photoHashesCsv TEXT")
            }
        }

        fun build(context: Context): MedlogDatabase =
            Room.databaseBuilder(context, MedlogDatabase::class.java, "medlog.db")
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}

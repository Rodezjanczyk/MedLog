package pl.medlog.sync.backup

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import pl.medlog.data.MedlogRepository
import pl.medlog.data.db.EventEntity
import pl.medlog.data.settings.SettingsStore
import pl.medlog.scan.GtinStore
import pl.medlog.scan.PhotoStore
import pl.medlog.sync.merge.MergeEngine
import java.io.File
import java.io.FilterOutputStream
import java.io.OutputStream

/**
 * Export / import of the encrypted `.medlog` file via the Storage Access Framework.
 * Format and crypto live in [BackupFile], merge decisions in [MergeEngine]; this class only
 * gathers local state and applies the plan.
 */
class BackupManager(
    private val context: Context,
    private val repository: MedlogRepository,
    private val settingsStore: SettingsStore,
    private val gtinStore: GtinStore,
    private val photoStore: PhotoStore,
) {
    data class ExportSummary(val events: Int, val photos: Int, val bytes: Long)

    /** A decrypted, unpacked backup waiting for the user's "Importuj". */
    data class PreparedImport(val read: BackupFile.ReadResult, val plan: MergeEngine.Plan)

    data class ImportSummary(val events: Int, val photos: Int, val settingsApplied: Boolean, val gtinLinks: Int)

    private val workDir: File get() = File(context.cacheDir, "import")

    suspend fun export(target: Uri, password: CharArray): ExportSummary = withContext(Dispatchers.IO) {
        val events = repository.allEvents().map { it.toWire() }
        val photos = PhotoRefs.referenced(events).filter(photoStore::exists).toSet()
        val contents = BackupContents(
            createdAt = System.currentTimeMillis(),
            appVersionCode = appVersionCode(),
            sourceDeviceId = repository.deviceId(),
            events = events,
            settings = settingsStore.settings.first(),
            gtinLinks = gtinStore.learned(),
            photoHashes = photos,
        )
        val out = context.contentResolver.openOutputStream(target, "wt") ?: error("Nie można zapisać pliku.")
        val counting = CountingStream(out)
        BackupFile.write(counting, password, contents, photo = { h ->
            photoStore.fileFor(h).takeIf { it.exists() }?.inputStream()
        })
        ExportSummary(events.size, photos.size, counting.count)
    }

    /** Decrypts into the cache and computes what would change. Throws [BackupException]. */
    suspend fun prepareImport(source: Uri, password: CharArray): PreparedImport = withContext(Dispatchers.IO) {
        val read = context.contentResolver.openInputStream(source)?.use { BackupFile.read(it, password, workDir) }
            ?: throw BackupException(BackupError.NOT_A_BACKUP)
        var planned = false
        try {
            val c = read.contents
            val plan = MergeEngine.plan(
                localEventIds = repository.eventIds(),
                localPhotoHashes = photoStore.allHashes(),
                localSettings = settingsStore.settings.first(),
                localGtinLinks = gtinStore.learned(),
                incomingEvents = c.events,
                incomingPhotoHashes = c.photoHashes,
                incomingSettings = c.settings,
                incomingGtinLinks = c.gtinLinks,
            )
            PreparedImport(read, plan).also { planned = true }
        } finally {
            if (!planned) discardImport() // don't leave decrypted photos in the cache
        }
    }

    /**
     * Applies a prepared import: photos first (so no event ever points at a missing file),
     * then settings, then events — whose rebuild also reschedules reminders with the new settings.
     */
    suspend fun applyImport(p: PreparedImport): ImportSummary = withContext(Dispatchers.IO) {
        try {
            p.plan.missingPhotos.forEach { photoStore.importFile(it, File(p.read.photosDir, "$it.jpg")) }
            p.plan.settingsToApply?.let { settingsStore.restore(it) }
            p.plan.gtinLinksToAdd.forEach { (gtin, profileId) -> gtinStore.link(gtin, profileId) }
            repository.importEvents(p.plan.newEvents.map { it.toEntity() })
            ImportSummary(
                events = p.plan.newEvents.size,
                photos = p.plan.missingPhotos.size,
                settingsApplied = p.plan.settingsToApply != null,
                gtinLinks = p.plan.gtinLinksToAdd.size,
            )
        } finally {
            discardImport()
        }
    }

    fun discardImport() {
        workDir.deleteRecursively()
    }

    private fun appVersionCode(): Int =
        androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(
            context.packageManager.getPackageInfo(context.packageName, 0),
        ).toInt()

    private class CountingStream(out: OutputStream) : FilterOutputStream(out) {
        var count = 0L
            private set

        override fun write(b: Int) {
            out.write(b); count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len); count += len
        }
    }
}

private fun EventEntity.toWire() =
    WireEvent(id, deviceId, deviceSeq, createdAt, type, entityType, entityId, payloadJson)

private fun WireEvent.toEntity() =
    EventEntity(id, deviceId, deviceSeq, createdAt, type, entityType, entityId, payloadJson)

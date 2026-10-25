package pl.medlog.sync.merge

import pl.medlog.data.settings.MedlogSettings
import pl.medlog.sync.backup.WireEvent

/**
 * Decides what an import (backup file now, Nearby sync later) adds to this device. Pure:
 * the repository applies the plan in one transaction and rebuilds the projections.
 *
 * - Events: union by id — the log is append-only, so merging never edits or deletes anything,
 *   and importing the same file twice adds nothing the second time.
 * - Photos: content-addressed, so "missing" is simply "hash not present here".
 * - Settings: last writer wins by `updatedAt`; a tie keeps the local ones.
 * - GTIN links: union; on a conflicting GTIN the local link wins.
 */
object MergeEngine {

    data class Plan(
        /** Sorted by (createdAt, id), duplicates removed. */
        val newEvents: List<WireEvent>,
        val knownEvents: Int,
        val missingPhotos: Set<String>,
        val knownPhotos: Int,
        /** Non-null when the incoming settings are newer and should replace the local ones. */
        val settingsToApply: MedlogSettings?,
        val gtinLinksToAdd: Map<String, String>,
    ) {
        val isEmpty: Boolean
            get() = newEvents.isEmpty() && missingPhotos.isEmpty() && settingsToApply == null && gtinLinksToAdd.isEmpty()
    }

    fun plan(
        localEventIds: Set<String>,
        localPhotoHashes: Set<String>,
        localSettings: MedlogSettings,
        localGtinLinks: Map<String, String>,
        incomingEvents: List<WireEvent>,
        incomingPhotoHashes: Set<String>,
        incomingSettings: MedlogSettings?,
        incomingGtinLinks: Map<String, String>,
    ): Plan {
        val unique = incomingEvents.distinctBy { it.id }
        val fresh = unique.filter { it.id !in localEventIds }
            .sortedWith(compareBy<WireEvent> { it.createdAt }.thenBy { it.id })
        val missing = incomingPhotoHashes - localPhotoHashes
        return Plan(
            newEvents = fresh,
            knownEvents = unique.size - fresh.size,
            missingPhotos = missing,
            knownPhotos = incomingPhotoHashes.size - missing.size,
            settingsToApply = incomingSettings?.takeIf { it.updatedAt > localSettings.updatedAt },
            gtinLinksToAdd = incomingGtinLinks.filterKeys { it !in localGtinLinks },
        )
    }
}

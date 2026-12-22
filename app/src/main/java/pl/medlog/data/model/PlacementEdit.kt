package pl.medlog.data.model

import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** The correction form for one saved placement. Text fields are as typed. */
data class PlacementDraft(
    val product: ProductProfile,
    val site: BodySite,
    val appliedAt: Instant,
    /** Null while the placement is still worn: a correction never ends it. */
    val removedAt: Instant?,
    val lot: String,
    val serialNumber: String,
    val expiryDate: String,
    val wearHours: Int,
    val note: String,
)

/**
 * Correcting a saved placement: what may be saved and which fields go into PLACEMENT_EDITED.
 * Pure — tested in PlacementEditTest.
 */
object PlacementEdit {

    enum class Problem(val plLabel: String) {
        APPLIED_IN_FUTURE("Założenie jest w przyszłości."),
        REMOVED_IN_FUTURE("Zdjęcie jest w przyszłości."),
        REMOVED_BEFORE_APPLIED("Zdjęcie jest wcześniej niż założenie."),
        BEFORE_PREVIOUS("To wcześniej niż założenie poprzedniego."),
        BAD_EXPIRY("Data ważności: wpisz RRRR-MM-DD, np. 2027-03-31."),
    }

    /** Entries saved together with the corrected one: they share its application time to the millisecond. */
    data class Linked(
        /** Ended when this one was applied ("Wymień na nowe"). */
        val endedThen: List<Placement> = emptyList(),
        /** Reservoir changed together with this set. */
        val appliedThen: List<Placement> = emptyList(),
    ) {
        val isEmpty: Boolean get() = endedThen.isEmpty() && appliedThen.isEmpty()
    }

    fun draftOf(p: Placement) = PlacementDraft(
        product = productOf(p),
        site = p.site,
        appliedAt = p.appliedAt,
        removedAt = p.removedAt,
        lot = p.lot.orEmpty(),
        serialNumber = p.serialNumber.orEmpty(),
        expiryDate = p.expiryDate.orEmpty(),
        wearHours = p.wearHours,
        note = p.note.orEmpty(),
    )

    /** The product as saved on the entry; it may no longer be in the catalog. */
    fun productOf(p: Placement) = ProductProfile(
        id = p.profileId.orEmpty(),
        category = p.category,
        manufacturer = p.manufacturer,
        model = p.model,
        refNumber = p.refNumber.orEmpty(),
        wearHours = p.wearHours,
        warnBeforeHours = p.warnBeforeHours,
    )

    fun linked(p: Placement, all: List<Placement>): Linked {
        val isSet = p.category == Category.INFUSION_SET
        val others = all.filter { it.id != p.id }
        return Linked(
            endedThen = others.filter {
                it.removedAt == p.appliedAt &&
                    (it.category == p.category || (isSet && it.category == Category.RESERVOIR))
            },
            appliedThen = others.filter {
                isSet && it.category == Category.RESERVOIR && it.appliedAt == p.appliedAt
            },
        )
    }

    fun appliedChanged(p: Placement, d: PlacementDraft): Boolean = !sameMinute(d.appliedAt, p.appliedAt)

    /** @param moved entries that will follow the new application time (empty = leave them alone) */
    fun problem(p: Placement, d: PlacementDraft, moved: Linked, now: Instant): Problem? {
        // Pickers work in whole minutes, so limits are compared in minutes (as in DislodgeTime).
        val applied = d.appliedAt.minute()
        val removed = d.removedAt?.minute()
        val appliedChanged = appliedChanged(p, d)
        val removedChanged = removedChanged(p, d)
        return when {
            appliedChanged && applied > now.minute() -> Problem.APPLIED_IN_FUTURE
            removedChanged && removed != null && removed > now.minute() -> Problem.REMOVED_IN_FUTURE
            (appliedChanged || removedChanged) && removed != null && removed < applied -> Problem.REMOVED_BEFORE_APPLIED
            appliedChanged && moved.endedThen.any { applied < it.appliedAt.minute() } -> Problem.BEFORE_PREVIOUS
            expiryChanged(p, d) && d.expiryDate.isNotBlank() && parseExpiry(d.expiryDate) == null -> Problem.BAD_EXPIRY
            else -> null
        }
    }

    /**
     * Every correction to append, by placement id: only fields that really changed, so an untouched
     * field is never overwritten. Empty = nothing to save. Call only when [problem] is null.
     */
    fun changes(p: Placement, d: PlacementDraft, moved: Linked, now: Instant): Map<String, Map<String, Any?>> {
        val own = LinkedHashMap<String, Any?>()
        if (d.product.id != p.profileId.orEmpty()) {
            own["profileId"] = d.product.id
            own["manufacturer"] = d.product.manufacturer
            own["model"] = d.product.model
            own["refNumber"] = d.product.refNumber.ifBlank { null }
        }
        if (d.site != p.site) own["site"] = d.site.name

        val newApplied = if (appliedChanged(p, d)) {
            val earliest = moved.endedThen.maxOfOrNull { it.appliedAt } ?: Instant.EPOCH
            d.appliedAt.coerceAtMost(now).coerceAtLeast(earliest)
        } else {
            p.appliedAt
        }
        if (newApplied != p.appliedAt) own["appliedAt"] = newApplied.toEpochMilli()

        if (p.removedAt != null && d.removedAt != null) {
            val wanted = if (removedChanged(p, d)) d.removedAt.coerceAtMost(now) else p.removedAt
            // Same minute, earlier seconds: pull the end up to the start. Old odd data stays as it was.
            val newRemoved = if (own.containsKey("appliedAt") || removedChanged(p, d)) wanted.coerceAtLeast(newApplied) else wanted
            if (newRemoved != p.removedAt) own["removedAt"] = newRemoved.toEpochMilli()
        }

        putText(own, "lot", p.lot, d.lot)
        putText(own, "serialNumber", p.serialNumber, d.serialNumber)
        if (expiryChanged(p, d)) own["expiryDate"] = parseExpiry(d.expiryDate)
        if (d.wearHours != p.wearHours) own["wearHours"] = d.wearHours
        putText(own, "note", p.note, d.note)

        val out = LinkedHashMap<String, Map<String, Any?>>()
        if (own.isNotEmpty()) out[p.id] = own
        if (newApplied != p.appliedAt) {
            val at = newApplied.toEpochMilli()
            moved.endedThen.forEach { out[it.id] = mapOf("removedAt" to at) }
            moved.appliedThen.forEach { out[it.id] = mapOf("appliedAt" to at) }
        }
        return out
    }

    /** ISO date, also typed without dashes (number keyboards often lack them). Null = blank or not a date. */
    fun parseExpiry(text: String): String? {
        val t = text.trim()
        val iso = if (t.length == 8 && t.all { it in '0'..'9' }) {
            "${t.take(4)}-${t.substring(4, 6)}-${t.drop(6)}"
        } else {
            t
        }
        return runCatching { LocalDate.parse(iso).toString() }.getOrNull()
    }

    private fun removedChanged(p: Placement, d: PlacementDraft): Boolean =
        p.removedAt != null && d.removedAt != null && !sameMinute(p.removedAt, d.removedAt)

    private fun expiryChanged(p: Placement, d: PlacementDraft) = d.expiryDate.trim() != p.expiryDate.orEmpty().trim()

    private fun putText(out: MutableMap<String, Any?>, key: String, old: String?, new: String) {
        val value = new.trim().ifEmpty { null }
        if (value != old?.trim()?.ifEmpty { null }) out[key] = value
    }

    private fun Instant.minute(): Instant = truncatedTo(ChronoUnit.MINUTES)
    private fun sameMinute(a: Instant, b: Instant) = a.minute() == b.minute()
}

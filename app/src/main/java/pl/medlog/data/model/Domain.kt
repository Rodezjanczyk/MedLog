package pl.medlog.data.model

import java.time.Duration
import java.time.Instant

/** What kind of thing is stuck to the body. Only the first two are active in v1. */
enum class Category(val plLabel: String) {
    INFUSION_SET("Wkłucie"),
    CGM_SENSOR("Sensor"),
    RESERVOIR("Zbiornik"),
    OTHER("Inne");

    companion object {
        val v1 = listOf(INFUSION_SET, CGM_SENSOR)
        fun parse(s: String?) = entries.firstOrNull { it.name == s } ?: OTHER
    }
}

/**
 * Body location. New placements offer only [Sites.forCategory]; the upper/lower abdomen
 * entries stay so that old events keep parsing.
 */
enum class BodySite(val plLabel: String) {
    ABDOMEN_LEFT("Brzuch — lewa strona"),
    ABDOMEN_RIGHT("Brzuch — prawa strona"),
    ABDOMEN_LEFT_UPPER("Brzuch — lewy górny"),
    ABDOMEN_LEFT_LOWER("Brzuch — lewy dolny"),
    ABDOMEN_RIGHT_UPPER("Brzuch — prawy górny"),
    ABDOMEN_RIGHT_LOWER("Brzuch — prawy dolny"),
    ARM_LEFT("Ramię — lewe"),
    ARM_RIGHT("Ramię — prawe"),
    THIGH_LEFT("Noga — lewa"),
    THIGH_RIGHT("Noga — prawa"),
    BUTTOCK_LEFT("Pośladek — lewy"),
    BUTTOCK_RIGHT("Pośladek — prawy"),
    OTHER("Inne / nie podano");

    companion object {
        fun parse(s: String?) = entries.firstOrNull { it.name == s } ?: OTHER
    }
}

/** How a placement ended. */
enum class Outcome(val plLabel: String) {
    SCHEDULED("Wymiana planowa"),
    FAILED("Awaria"),
    DISLODGED("Wypadło / odkleiło się"),
    REACTION("Odczyn w miejscu wkłucia");

    companion object {
        fun parse(s: String?) = entries.firstOrNull { it.name == s }
    }
}

/** Event-log event types. The log is the source of truth; everything else is a projection. */
enum class EventType {
    PLACEMENT_APPLIED,
    PLACEMENT_REMOVED,
    PLACEMENT_FAILED,
    PLACEMENT_DISLODGED,
    PLACEMENT_SITE_REACTION,
    PLACEMENT_NOTE,
    PLACEMENT_EDITED,
    PLACEMENT_PHOTO_ADDED,
    PROFILE_UPSERTED;

    companion object {
        fun parse(s: String) = entries.first { it.name == s }
    }
}

const val ENTITY_PLACEMENT = "placement"
const val ENTITY_PROFILE = "profile"

/** A product template: defaults for a kind of set/sensor. Seeded, user-editable. */
data class ProductProfile(
    val id: String,
    val category: Category,
    val manufacturer: String,
    val model: String,
    val refNumber: String,
    val wearHours: Int,
    val warnBeforeHours: Int,
    val builtIn: Boolean = false,
) {
    val displayName: String get() = model
}

/** One physical set/sensor worn on the body. Projected from events. */
data class Placement(
    val id: String,
    val profileId: String?,
    val category: Category,
    val manufacturer: String,
    val model: String,
    val refNumber: String?,
    val lot: String?,
    val serialNumber: String?,
    val expiryDate: String?,      // ISO yyyy-MM-dd, as read off the box
    val site: BodySite,
    val appliedAt: Instant,
    val wearHours: Int,
    val warnBeforeHours: Int,
    val removedAt: Instant?,
    val outcome: Outcome?,
    val barcodeRaw: String?,
    val note: String?,
    val photoHashes: List<String> = emptyList(),
) {
    val plannedChangeAt: Instant get() = appliedAt.plus(Duration.ofHours(wearHours.toLong()))
    val isActive: Boolean get() = removedAt == null

    fun timeLeft(now: Instant): Duration = Duration.between(now, plannedChangeAt)
    fun wearTime(now: Instant): Duration = Duration.between(appliedAt, removedAt ?: now)
    fun isOverdue(now: Instant): Boolean = isActive && now.isAfter(plannedChangeAt)
}

/** An entry on a placement's timeline. */
data class TimelineEntry(
    val id: String,
    val placementId: String,
    val at: Instant,
    val type: EventType,
    val note: String?,
    val symptom: String?,
    val deviceMessage: String?,
    val outcome: Outcome?,
)

/**
 * What a photo shows. Stored as [key] in the `kind` field of PLACEMENT_PHOTO_ADDED
 * (a free-form string in the payload, so new kinds stay backward compatible).
 * Photos attached to PLACEMENT_APPLIED come from the label scan, i.e. [BOX].
 */
enum class PhotoKind(val key: String, val plLabel: String) {
    BOX("box", "Opakowanie / etykieta"),
    ERROR_SCREEN("error_screen", "Ekran błędu"),
    SITE("site", "Miejsce wkłucia"),
    OTHER("attachment", "Inne zdjęcie");

    companion object {
        /** Unknown or missing kinds (incl. the stage-2 "attachment") read as [OTHER]. */
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: OTHER
    }
}

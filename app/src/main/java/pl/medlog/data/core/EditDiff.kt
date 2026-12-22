package pl.medlog.data.core

import org.json.JSONArray
import org.json.JSONObject
import pl.medlog.data.db.PlacementProjection

/**
 * What one PLACEMENT_EDITED event changed, kept in the timeline row's `note` as compact JSON
 * (`{"site":["ARM_LEFT","ARM_RIGHT"]}`), so no schema change is needed. Values are raw; the UI
 * turns them into text. Pure — tested in ProjectorEditedTest.
 */
object EditDiff {
    data class Change(val field: String, val from: String?, val to: String?)

    private val fields: List<Pair<String, (PlacementProjection) -> String?>> = listOf(
        "model" to { it.model },
        "site" to { it.site },
        "appliedAt" to { it.appliedAt.toString() },
        "removedAt" to { it.removedAt?.toString() },
        "lot" to { it.lot },
        "serialNumber" to { it.serialNumber },
        "expiryDate" to { it.expiryDate },
        "wearHours" to { it.wearHours.toString() },
        "note" to { it.note },
    )

    /** Null when nothing visible changed. */
    fun encode(before: PlacementProjection, after: PlacementProjection): String? {
        val o = JSONObject()
        for ((key, read) in fields) {
            val from = read(before)
            val to = read(after)
            if (from != to) o.put(key, JSONArray().put(from ?: JSONObject.NULL).put(to ?: JSONObject.NULL))
        }
        return if (o.length() == 0) null else o.toString()
    }

    /** Changes in display order; empty for a missing or unreadable note. */
    fun decode(note: String?): List<Change> {
        val o = note?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return emptyList()
        return fields.mapNotNull { (key, _) ->
            val pair = o.optJSONArray(key) ?: return@mapNotNull null
            fun at(i: Int) = if (pair.isNull(i)) null else pair.optString(i)
            Change(key, at(0), at(1))
        }
    }
}

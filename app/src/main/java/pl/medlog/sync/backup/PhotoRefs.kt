package pl.medlog.sync.backup

import org.json.JSONObject

/** Photo hashes referenced by events — what a backup has to carry. Unknown or broken payloads are skipped. */
object PhotoRefs {
    private val HASH = Regex("[0-9a-f]{64}")

    fun referenced(events: List<WireEvent>): Set<String> = events.flatMap { e ->
        val arr = runCatching { JSONObject(e.payloadJson).optJSONArray("photoHashes") }.getOrNull()
            ?: return@flatMap emptyList()
        (0 until arr.length()).mapNotNull { arr.optString(it, "").takeIf(HASH::matches) }
    }.toSet()
}

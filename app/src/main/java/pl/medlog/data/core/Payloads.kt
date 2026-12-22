package pl.medlog.data.core

import org.json.JSONArray
import org.json.JSONObject
import pl.medlog.data.model.BodySite
import pl.medlog.data.model.Category
import pl.medlog.data.model.ProductProfile

/**
 * Event payloads are small flat JSON objects. Kept hand-rolled (org.json, no extra
 * dependency) so the wire format stays obvious and stable for sync + file import.
 */
object Payloads {

    fun applied(
        profileId: String?,
        category: Category,
        manufacturer: String,
        model: String,
        refNumber: String?,
        lot: String?,
        serialNumber: String?,
        expiryDate: String?,
        site: BodySite,
        appliedAt: Long,
        wearHours: Int,
        warnBeforeHours: Int,
        barcodeRaw: String?,
        note: String?,
        photoHashes: List<String> = emptyList(),
    ): String = JSONObject().apply {
        put("profileId", profileId ?: JSONObject.NULL)
        put("category", category.name)
        put("manufacturer", manufacturer)
        put("model", model)
        put("refNumber", refNumber ?: JSONObject.NULL)
        put("lot", lot ?: JSONObject.NULL)
        put("serialNumber", serialNumber ?: JSONObject.NULL)
        put("expiryDate", expiryDate ?: JSONObject.NULL)
        put("site", site.name)
        put("appliedAt", appliedAt)
        put("wearHours", wearHours)
        put("warnBeforeHours", warnBeforeHours)
        put("barcodeRaw", barcodeRaw ?: JSONObject.NULL)
        put("note", note ?: JSONObject.NULL)
        put("photoHashes", JSONArray(photoHashes))
    }.toString()

    fun photoAdded(at: Long, hashes: List<String>, kind: String?): String = JSONObject().apply {
        put("at", at)
        put("photoHashes", JSONArray(hashes))
        put("kind", kind ?: JSONObject.NULL)
    }.toString()

    fun removed(at: Long, note: String?): String = JSONObject().apply {
        put("at", at)
        put("note", note ?: JSONObject.NULL)
    }.toString()

    fun failed(at: Long, symptom: String?, deviceMessage: String?, note: String?): String =
        JSONObject().apply {
            put("at", at)
            put("symptom", symptom ?: JSONObject.NULL)
            put("deviceMessage", deviceMessage ?: JSONObject.NULL)
            put("note", note ?: JSONObject.NULL)
        }.toString()

    fun dislodged(at: Long, note: String?): String = JSONObject().apply {
        put("at", at)
        put("note", note ?: JSONObject.NULL)
    }.toString()

    fun siteReaction(at: Long, severity: String?, note: String?): String = JSONObject().apply {
        put("at", at)
        put("severity", severity ?: JSONObject.NULL)
        put("note", note ?: JSONObject.NULL)
    }.toString()

    fun note(at: Long, text: String): String = JSONObject().apply {
        put("at", at)
        put("text", text)
    }.toString()

    /** Only the corrected fields; an explicit null clears an optional one. */
    fun edited(fields: Map<String, Any?>): String = JSONObject().apply {
        for ((k, v) in fields) put(k, v ?: JSONObject.NULL)
    }.toString()

    fun profileUpserted(p: ProductProfile): String = JSONObject().apply {
        put("id", p.id)
        put("category", p.category.name)
        put("manufacturer", p.manufacturer)
        put("model", p.model)
        put("refNumber", p.refNumber)
        put("wearHours", p.wearHours)
        put("warnBeforeHours", p.warnBeforeHours)
    }.toString()

    fun parse(json: String): JSONObject = JSONObject(json)
}

fun JSONObject.strOrNull(key: String): String? =
    if (isNull(key) || !has(key)) null else optString(key)

fun JSONObject.longOr(key: String, default: Long): Long =
    if (isNull(key) || !has(key)) default else optLong(key, default)

fun JSONObject.intOr(key: String, default: Int): Int =
    if (isNull(key) || !has(key)) default else optInt(key, default)

fun JSONObject.stringList(key: String): List<String> {
    if (!has(key) || isNull(key)) return emptyList()
    val arr = optJSONArray(key) ?: return emptyList()
    return (0 until arr.length()).mapNotNull { arr.optString(it, null)?.takeIf(String::isNotBlank) }
}

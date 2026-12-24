package app.petalbook.android

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Plain maps and lists, so that what is done with them can be tested without a device. */
object Json {
    fun map(text: String): Map<String, Any?>? = try { map(JSONObject(text)) } catch (_: JSONException) { null }
    fun list(text: String): List<Any?>? = try { list(JSONArray(text)) } catch (_: JSONException) { null }
    fun text(map: Map<String, Any?>): String = JSONObject(map).toString()
    fun text(list: List<Any?>): String = JSONArray(list).toString()

    private fun map(json: JSONObject): Map<String, Any?> = json.keys().asSequence().associateWith { value(json.get(it)) }
    private fun list(json: JSONArray): List<Any?> = (0 until json.length()).map { value(json.get(it)) }
    private fun value(value: Any?): Any? = when (value) {
        JSONObject.NULL -> null
        is JSONObject -> map(value)
        is JSONArray -> list(value)
        else -> value
    }
}

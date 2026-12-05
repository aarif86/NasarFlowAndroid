package sg.nasar.flow.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** On-device only. Nothing here is ever sent anywhere. */
object DictionaryStore {
    private const val PREFS = "nasarflow_dictionary"
    private const val KEY = "entries"

    fun load(context: Context): List<DictionaryEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                DictionaryEntry(o.getString("s"), o.getString("r"))
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, entries: List<DictionaryEntry>) {
        val arr = JSONArray()
        entries.forEach { arr.put(JSONObject().put("s", it.spoken).put("r", it.replacement)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    /** Applies the saved dictionary to [text]. */
    fun apply(context: Context, text: String): String = DictionaryMatcher(load(context)).apply(text)
}

/** One dictation: [raw] is exactly what the model produced; [text] is after dictionary fixes. */
data class HistoryItem(val timeMillis: Long, val raw: String, val text: String)

object HistoryStore {
    private const val PREFS = "nasarflow_history"
    private const val KEY = "items"
    private const val MAX = 200

    fun load(context: Context): List<HistoryItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                HistoryItem(o.getLong("t"), o.getString("raw"), o.getString("x"))
            }
        }.getOrDefault(emptyList())
    }

    private fun save(context: Context, items: List<HistoryItem>) {
        val arr = JSONArray()
        items.forEach { arr.put(JSONObject().put("t", it.timeMillis).put("raw", it.raw).put("x", it.text)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    /** Newest first. Returns the updated list. */
    fun add(context: Context, item: HistoryItem): List<HistoryItem> =
        (listOf(item) + load(context)).take(MAX).also { save(context, it) }

    fun clear(context: Context) = save(context, emptyList())
}

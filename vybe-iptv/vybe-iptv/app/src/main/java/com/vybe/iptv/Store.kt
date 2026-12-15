package com.vybe.iptv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Source choisie et favoris, gardés sur l'appareil. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("iptv", Context.MODE_PRIVATE)

    var type: String
        get() = prefs.getString("type", "").orEmpty()
        set(v) = prefs.edit().putString("type", v).apply()

    fun get(name: String): String = prefs.getString(name, "").orEmpty()
    fun put(name: String, value: String) = prefs.edit().putString(name, value).apply()

    val favorites: LinkedHashMap<String, Item> by lazy { read("favorites") }
    val recents: LinkedHashMap<String, Item> by lazy { read("recents") }

    /** Retourne true si l'élément vient d'être ajouté. */
    fun toggleFavorite(item: Item): Boolean {
        val added = favorites.remove(item.key) == null
        if (added) favorites[item.key] = item
        write("favorites", favorites.values)
        return added
    }

    /** Le dernier élément regardé passe en tête ; on en garde 30. */
    fun addRecent(item: Item) {
        val list = listOf(item) + recents.values.filter { it.key != item.key }
        recents.clear()
        list.take(30).forEach { recents[it.key] = it }
        write("recents", recents.values)
    }

    fun resumeAt(item: Item): Long = prefs.getLong("pos:${item.url}", 0L)

    fun saveResume(item: Item, millis: Long) {
        val edit = prefs.edit()
        if (millis > 0) edit.putLong("pos:${item.url}", millis) else edit.remove("pos:${item.url}")
        edit.apply()
    }

    fun clearLists() {
        favorites.clear()
        recents.clear()
        prefs.edit().remove("favorites").remove("recents").apply()
    }

    private fun read(name: String): LinkedHashMap<String, Item> {
        val map = LinkedHashMap<String, Item>()
        val arr = JSONArray(prefs.getString(name, "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val item = Item(
                o.getString("name"), o.getString("url"), o.getString("group"),
                Kind.valueOf(o.getString("kind")), o.optString("seriesId"),
                o.optString("userAgent"), o.optString("referer"),
                o.optString("logo"), o.optString("streamId")
            )
            map[item.key] = item
        }
        return map
    }

    private fun write(name: String, items: Collection<Item>) {
        val arr = JSONArray()
        for (f in items) arr.put(
            JSONObject().put("name", f.name).put("url", f.url).put("group", f.group)
                .put("kind", f.kind.name).put("seriesId", f.seriesId)
                .put("userAgent", f.userAgent).put("referer", f.referer)
                .put("logo", f.logo).put("streamId", f.streamId)
        )
        prefs.edit().putString(name, arr.toString()).apply()
    }
}

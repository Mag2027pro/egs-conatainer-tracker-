package com.vybe.iptv

import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Xtream(server: String, private val user: String, private val pass: String) {
    private val base = server.trim().trimEnd('/').let { if ("://" in it) it else "http://$it" }

    private fun call(params: String): String {
        val url = "$base/player_api.php?username=${Uri.encode(user)}&password=${Uri.encode(pass)}$params"
        return Net.open(url).bufferedReader().use { it.readText() }
    }

    private fun stream(type: String, id: String, ext: String) =
        "$base/$type/${Uri.encode(user)}/${Uri.encode(pass)}/$id.$ext"

    /** "null" est renvoyé tel quel par certains serveurs. */
    private fun JSONObject.text(name: String) = if (isNull(name)) "" else optString(name)

    /** Date de fin d'abonnement, ou texte vide si le serveur ne la donne pas. */
    fun expiry(): String {
        val info = JSONObject(call("")).optJSONObject("user_info") ?: return ""
        val seconds = info.text("exp_date").toLongOrNull() ?: return ""
        return SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date(seconds * 1000))
    }

    /** Programme en cours puis suivant, ex. "20:00  Journal". Les titres arrivent en base64. */
    fun epg(streamId: String): List<String> {
        val root = JSONObject(call("&action=get_short_epg&stream_id=$streamId&limit=2"))
        val list = root.optJSONArray("epg_listings") ?: return emptyList()
        return (0 until list.length()).map {
            val e = list.getJSONObject(it)
            val title = String(Base64.decode(e.optString("title"), Base64.DEFAULT))
            "${e.optString("start").drop(11).take(5)}  $title"
        }
    }

    fun checkLogin() {
        val info = JSONObject(call("")).optJSONObject("user_info")
        if (info == null || info.optString("auth") == "0") throw IOException("Identifiants refusés")
    }

    fun load(kind: Kind): List<Item> {
        val type = when (kind) { Kind.LIVE -> "live"; Kind.MOVIE -> "vod"; Kind.SERIES -> "series" }
        val groups = HashMap<String, String>()
        val cats = JSONArray(call("&action=get_${type}_categories"))
        for (i in 0 until cats.length()) {
            val o = cats.getJSONObject(i)
            groups[o.optString("category_id")] = o.optString("category_name")
        }
        val action = if (kind == Kind.SERIES) "get_series" else "get_${type}_streams"
        val list = JSONArray(call("&action=$action"))
        val items = ArrayList<Item>(list.length())
        for (i in 0 until list.length()) {
            val o = list.getJSONObject(i)
            val name = o.optString("name")
            val group = groups[o.optString("category_id")] ?: "Sans catégorie"
            items.add(
                when (kind) {
                    Kind.LIVE -> Item(
                        name, stream("live", o.optString("stream_id"), "ts"), group, kind,
                        logo = o.text("stream_icon"), streamId = o.optString("stream_id")
                    )
                    Kind.MOVIE -> Item(
                        name,
                        stream("movie", o.optString("stream_id"), o.optString("container_extension", "mp4")),
                        group, kind, logo = o.text("stream_icon")
                    )
                    Kind.SERIES -> Item(name, "", group, kind, o.optString("series_id"), logo = o.text("cover"))
                }
            )
        }
        return items
    }

    fun episodes(series: Item): List<Item> {
        val root = JSONObject(call("&action=get_series_info&series_id=${series.seriesId}"))
        val seasons = ArrayList<JSONArray>()
        // Selon le serveur, "episodes" est un objet {saison: [...]} ou un tableau de tableaux.
        val obj = root.optJSONObject("episodes")
        if (obj != null) {
            obj.keys().asSequence().sortedBy { it.toIntOrNull() ?: 0 }
                .forEach { k -> obj.optJSONArray(k)?.let { seasons.add(it) } }
        } else {
            val arr = root.optJSONArray("episodes")
            if (arr != null) for (i in 0 until arr.length()) arr.optJSONArray(i)?.let { seasons.add(it) }
        }
        val items = ArrayList<Item>()
        for (season in seasons) for (i in 0 until season.length()) {
            val e = season.getJSONObject(i)
            val title = "S${e.optString("season")}E${e.optString("episode_num")}  ${e.optString("title")}"
            val url = stream("series", e.optString("id"), e.optString("container_extension", "mp4"))
            items.add(Item(title, url, series.name, Kind.SERIES, logo = series.logo))
        }
        return items
    }
}

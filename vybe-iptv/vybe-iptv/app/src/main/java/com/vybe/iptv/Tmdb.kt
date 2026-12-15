package com.vybe.iptv

import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.util.concurrent.Executors

/** Affiche, année et note réelles pour les films et séries déjà présents dans ta liste. */
class Tmdb(private val apiKey: String) {
    data class Info(val poster: String, val year: String, val rating: String, val overview: String)

    fun search(title: String, isSeries: Boolean): Info? {
        if (apiKey.isBlank() || title.isBlank()) return null
        val kind = if (isSeries) "tv" else "movie"
        val url = "https://api.themoviedb.org/3/search/$kind?api_key=${Uri.encode(apiKey)}" +
            "&query=${Uri.encode(title)}&language=fr-FR&include_adult=false"
        val body = Net.open(url).bufferedReader().use { it.readText() }
        val first = JSONObject(body).optJSONArray("results")?.optJSONObject(0) ?: return null
        val poster = first.optString("poster_path")
        val date = first.optString(if (isSeries) "first_air_date" else "release_date")
        return Info(
            poster = if (poster.isNotEmpty()) "https://image.tmdb.org/t/p/w342$poster" else "",
            year = date.take(4),
            rating = String.format(java.util.Locale.FRANCE, "%.1f", first.optDouble("vote_average", 0.0)),
            overview = first.optString("overview")
        )
    }

    companion object {
        // Retire les balises de qualité, langue et les parenthèses pour ne garder que le titre.
        private val NOISE = Regex(
            """[\[(][^\])]*[\])]|\b(4K|UHD|FHD|HD|SD|VOST\w*|VF\w*|MULTI|HEVC|H265)\b""",
            RegexOption.IGNORE_CASE
        )

        fun clean(name: String) = NOISE.replace(name, " ").replace(Regex("\\s+"), " ").trim()
    }
}

/** Un seul appel par titre, même si plusieurs cases de la grille le demandent en même temps. */
object TmdbCache {
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val cache = HashMap<String, Tmdb.Info?>()
    private val pending = HashMap<String, MutableList<(Tmdb.Info?) -> Unit>>()

    fun lookup(apiKey: String, title: String, isSeries: Boolean, onResult: (Tmdb.Info?) -> Unit) {
        val key = (if (isSeries) "tv:" else "mv:") + Tmdb.clean(title).lowercase()
        if (apiKey.isBlank() || key.length < 4) { onResult(null); return }
        if (cache.containsKey(key)) { onResult(cache[key]); return }
        val waiters = pending[key]
        if (waiters != null) { waiters.add(onResult); return }
        pending[key] = mutableListOf(onResult)
        pool.execute {
            val info = runCatching { Tmdb(apiKey).search(Tmdb.clean(title), isSeries) }.getOrNull()
            main.post {
                cache[key] = info
                pending.remove(key)?.forEach { it(info) }
            }
        }
    }
}

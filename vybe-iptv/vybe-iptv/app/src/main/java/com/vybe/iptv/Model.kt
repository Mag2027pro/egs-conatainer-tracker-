package com.vybe.iptv

enum class Kind { LIVE, MOVIE, SERIES }

/** Une chaîne, un film, un épisode ou une série (url vide, seriesId rempli). */
data class Item(
    val name: String,
    val url: String,
    val group: String,
    val kind: Kind,
    val seriesId: String = "",
    val userAgent: String = "",
    val referer: String = "",
    val logo: String = "",
    val streamId: String = ""
) {
    val key: String get() = if (seriesId.isEmpty()) url else "series:$seriesId"
}

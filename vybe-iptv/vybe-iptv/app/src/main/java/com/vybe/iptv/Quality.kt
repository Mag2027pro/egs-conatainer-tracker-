package com.vybe.iptv

/** Choix de qualité. "height" = 0 : automatique. */
enum class Quality(val label: String, val width: Int, val height: Int) {
    AUTO("Auto", 0, 0),
    HD("720p", 1280, 720),
    FHD("1080p", 1920, 1080),
    UHD("4K", 3840, 2160);

    companion object {
        private val TAGS = Regex("\\b(4K|UHD|2160P?|FHD|1080P?|HD|720P?|SD|HEVC|H265)\\b", RegexOption.IGNORE_CASE)

        /** Qualité annoncée dans le nom d'une chaîne, ex. "Sport 1 FHD". */
        fun of(name: String): Quality {
            val tags = TAGS.findAll(name).map { it.value.uppercase().removeSuffix("P") }.toList()
            return when {
                tags.any { it == "4K" || it == "UHD" || it == "2160" } -> UHD
                tags.any { it == "FHD" || it == "1080" } -> FHD
                tags.any { it == "HD" || it == "720" } -> HD
                else -> AUTO
            }
        }

        private fun baseName(name: String) =
            TAGS.replace(name, "").lowercase().filter { it.isLetterOrDigit() }

        /** Position de la même chaîne dans la qualité voulue, ou -1. */
        fun sibling(list: List<Item>, current: Int, wanted: Quality): Int {
            val item = list[current]
            if (wanted == AUTO || item.kind != Kind.LIVE) return -1
            if (of(item.name) == wanted) return current
            val base = baseName(item.name)
            if (base.isEmpty()) return -1
            return list.indices.firstOrNull {
                list[it].kind == Kind.LIVE && of(list[it].name) == wanted && baseName(list[it].name) == base
            } ?: -1
        }
    }
}

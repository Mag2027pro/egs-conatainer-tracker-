package com.vybe.iptv

import java.io.BufferedReader
import java.net.URL

object M3uParser {
    private val GROUP = Regex("group-title=\"([^\"]*)\"")
    private val TVG_NAME = Regex("tvg-name=\"([^\"]*)\"")
    private val LOGO = Regex("tvg-logo=\"([^\"]*)\"")
    private val VOD_EXT = listOf(".mp4", ".mkv", ".avi", ".mov", ".m4v")

    fun parse(reader: BufferedReader, source: String = ""): List<Item> {
        val items = ArrayList<Item>()
        var name = ""
        var group = ""
        var logo = ""
        var agent = ""
        var referer = ""
        var hlsStream = false
        reader.forEachLine { raw ->
            val line = raw.trim().removePrefix("﻿")
            when {
                line.startsWith("#EXTINF") -> {
                    group = GROUP.find(line)?.groupValues?.get(1).orEmpty()
                    name = titleOf(line)
                    logo = LOGO.find(line)?.groupValues?.get(1).orEmpty()
                }
                line.startsWith("#EXTGRP:") -> group = line.substringAfter(':').trim()
                line.startsWith("#EXTVLCOPT:http-user-agent=") -> agent = line.substringAfter('=')
                line.startsWith("#EXTVLCOPT:http-referrer=") -> referer = line.substringAfter('=')
                line.startsWith("#EXT-X-") -> hlsStream = true
                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    // Format "adresse|User-Agent=...&Referer=..." utilisé par certaines listes.
                    var url = line.substringBefore('|')
                    for (option in line.substringAfter('|', "").split('&')) {
                        val value = option.substringAfter('=', "")
                        when (option.substringBefore('=').lowercase()) {
                            "user-agent" -> agent = value
                            "referer", "referrer" -> referer = value
                        }
                    }
                    if (!url.contains("://")) url = resolve(source, url, name)
                    if (url.isNotEmpty()) {
                        val title = name.ifEmpty { url.substringAfterLast('/') }
                        items.add(
                            Item(title, url, group.ifEmpty { "Sans catégorie" }, kindOf(url),
                                userAgent = agent, referer = referer, logo = logo)
                        )
                    }
                    name = ""
                    group = ""
                    agent = ""
                    referer = ""
                    logo = ""
                }
            }
        }
        // Le lien est lui-même un flux vidéo HLS, pas une liste de chaînes.
        if (hlsStream && source.isNotEmpty()) {
            return listOf(Item("Flux direct", source, "Sans catégorie", Kind.LIVE))
        }
        return items
    }

    /** Adresse relative : on la complète avec celle de la liste. */
    private fun resolve(source: String, path: String, name: String): String {
        if (source.isEmpty() || name.isEmpty()) return ""
        return runCatching { URL(URL(source), path).toString() }.getOrDefault("")
    }

    /** Le titre suit la première virgule située hors des guillemets. */
    private fun titleOf(line: String): String {
        var quoted = false
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') quoted = !quoted
            if (c == ',' && !quoted) {
                val title = line.substring(i + 1).trim()
                if (title.isNotEmpty()) return title
                break
            }
        }
        return TVG_NAME.find(line)?.groupValues?.get(1).orEmpty()
    }

    private fun kindOf(url: String): Kind {
        val path = url.substringBefore('?').lowercase()
        return when {
            "/series/" in path -> Kind.SERIES
            "/movie/" in path || VOD_EXT.any { path.endsWith(it) } -> Kind.MOVIE
            else -> Kind.LIVE
        }
    }
}

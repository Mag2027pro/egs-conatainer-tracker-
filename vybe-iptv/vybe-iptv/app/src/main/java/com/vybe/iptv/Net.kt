package com.vybe.iptv

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

const val USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20"

object Net {
    /** Ouvre une adresse en suivant aussi les redirections http <-> https. */
    fun open(address: String): InputStream {
        var url = URL(address)
        repeat(6) {
            val c = url.openConnection() as HttpURLConnection
            c.connectTimeout = 15000
            c.readTimeout = 60000
            c.setRequestProperty("User-Agent", USER_AGENT)
            c.instanceFollowRedirects = false
            val code = c.responseCode
            if (code in 300..399) {
                val next = c.getHeaderField("Location") ?: throw IOException("Redirection invalide")
                url = URL(url, next)
                c.disconnect()
            } else {
                if (code != 200) throw IOException("Le serveur répond : erreur $code")
                return c.inputStream
            }
        }
        throw IOException("Trop de redirections")
    }
}

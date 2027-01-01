package com.oziron.nod.files

import com.oziron.nod.connection.OriginSupport

/** Only allows downloads from the exact server origin, or a blob that belongs to that origin. */
object DownloadPolicy {
    fun isAllowedDownload(url: String, serverOrigin: String): Boolean {
        val server = OriginSupport.normalize(serverOrigin)
        val s = url.trim()
        if (s.startsWith("blob:", ignoreCase = true)) {
            val inner = s.substring(5)
            val origin = OriginSupport.originOfHttpsUrl(inner) ?: return false
            return origin == server
        }
        val origin = OriginSupport.originOfHttpsUrl(s) ?: return false
        return origin == server
    }
}

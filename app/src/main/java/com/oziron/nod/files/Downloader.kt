package com.oziron.nod.files

import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches an ordinary https download and writes the bytes unchanged to [output]. Returns `true`
 * only if a complete 2xx response was written; otherwise the caller has to throw the target
 * away.
 */
object Downloader {
    fun fetch(url: String, cookie: String?, output: OutputStream): Boolean {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                useCaches = false
            }
            if (!cookie.isNullOrEmpty()) connection.setRequestProperty("Cookie", cookie)
            connection.connect()
            if (connection.responseCode !in 200..299) {
                false
            } else {
                connection.inputStream.use { input -> input.copyTo(output) }
                true
            }
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { connection?.disconnect() }
        }
    }
}

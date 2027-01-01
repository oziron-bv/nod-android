package com.oziron.nod.connection

import java.net.HttpURLConnection
import java.net.URL

/** Result of signing in at `/api/access`. */
data class AccessResult(
    /** Raw Set-Cookie value (name, value and attributes), or null. */
    val cookie: String?,
    val error: ConnectionError?
)

/**
 * Signs in once at Nod's existing `/api/access` (POST with `{ "key": key }`). The request only
 * goes to the chosen origin and the key never ends up in a URL or a log.
 */
object NodAccess {
    fun authenticate(origin: String, token: String): AccessResult {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL("$origin/api/access").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 15_000
                doOutput = true
                useCaches = false
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Origin", origin)
            }
            val body = """{"key":${quote(token)}}"""
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status in 200..299) {
                val cookies = connection.headerFields.entries
                    .firstOrNull { (name, _) -> name?.equals("Set-Cookie", ignoreCase = true) == true }
                    ?.value
                    .orEmpty()
                AccessResult(cookies.firstOrNull(), null)
            } else {
                AccessResult(null, ErrorClassifier.classify(status, null))
            }
        } catch (t: Throwable) {
            AccessResult(null, ErrorClassifier.classify(null, t))
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun quote(value: String): String = buildString {
        append('"')
        for (c in value) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) append(String.format("\\u%04x", c.code)) else append(c)
            }
        }
        append('"')
    }
}

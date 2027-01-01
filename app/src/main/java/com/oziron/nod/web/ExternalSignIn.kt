package com.oziron.nod.web

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom

/**
 * External sign-in.
 *
 * Sign-in links open in the system browser, so the app never gives its cookie or key to a
 * provider. A provider that explicitly wants to return to this app (`redirect_uri` =
 * [CALLBACK_URI]) gets a random `state` made by the app, which is checked when the callback
 * arrives.
 */
object ExternalSignIn {

    const val CALLBACK_URI = "nodapp://oauth/callback"

    private const val STATE = "state"
    private const val REDIRECT = "redirect_uri"
    private const val ERROR = "error"

    /** A sign-in in progress: the browser URL, the fresh state and the page to return to. */
    data class Launch(val url: String, val state: String, val originalUrl: String)

    enum class Outcome { SUCCESS, CANCELLED, INVALID_STATE, IGNORED }

    /** The one sign-in in progress; process-wide, so a restarted activity does not lose it. */
    @Volatile
    var pending: Launch? = null

    fun newState(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        val builder = StringBuilder(64)
        for (byte in bytes) {
            builder.append("%02x".format(byte.toInt() and 0xff))
        }
        return builder.toString()
    }

    /** Only sign-ins that explicitly return to this app get an app state. */
    fun wantsAppCallback(url: String): Boolean {
        val redirect = rawQueryParam(url, REDIRECT) ?: return false
        return decode(redirect).trimEnd('/').equals(CALLBACK_URI, ignoreCase = true)
    }

    /** Builds the browser URL with a fresh state. It never contains a key or a cookie. */
    fun prepare(url: String, originalUrl: String, random: SecureRandom = SecureRandom()): Launch {
        val state = newState(random)
        return Launch(withParam(url, STATE, state), state, originalUrl)
    }

    fun isCallback(url: String): Boolean {
        val base = url.substringBefore('?').substringBefore('#').trimEnd('/')
        return base.equals(CALLBACK_URI, ignoreCase = true)
    }

    /**
     * The result of a callback. The state always has to match; after that an error parameter
     * (such as `access_denied`) means cancelled. A missing or different state is never a
     * success.
     */
    fun outcome(callbackUrl: String, expectedState: String?): Outcome {
        if (!isCallback(callbackUrl)) return Outcome.IGNORED
        val returned = rawQueryParam(callbackUrl, STATE)?.let { decode(it) }
        if (!OAuthCallbackValidator.matches(expectedState, returned)) {
            return Outcome.INVALID_STATE
        }
        val error = rawQueryParam(callbackUrl, ERROR)?.let { decode(it) }
        return if (error.isNullOrBlank()) Outcome.SUCCESS else Outcome.CANCELLED
    }

    private fun withParam(url: String, name: String, value: String): String {
        val fragmentIndex = url.indexOf('#')
        val base = if (fragmentIndex >= 0) url.substring(0, fragmentIndex) else url
        val fragment = if (fragmentIndex >= 0) url.substring(fragmentIndex) else ""
        val without = removeParam(base, name)
        val separator = if (without.contains('?')) "&" else "?"
        return "$without$separator${encode(name)}=${encode(value)}$fragment"
    }

    private fun removeParam(url: String, name: String): String {
        val queryIndex = url.indexOf('?')
        if (queryIndex < 0) return url
        val base = url.substring(0, queryIndex)
        val kept = url.substring(queryIndex + 1).split('&').filter { part ->
            part.isNotEmpty() && decode(part.substringBefore('=')) != name
        }
        return if (kept.isEmpty()) base else "$base?${kept.joinToString("&")}"
    }

    private fun rawQueryParam(url: String, name: String): String? {
        val query = try {
            URI(url).rawQuery
        } catch (_: Exception) {
            null
        } ?: url.substringAfter('?', "").substringBefore('#').ifEmpty { null }
        if (query.isNullOrEmpty()) return null
        for (part in query.split('&')) {
            val split = part.indexOf('=')
            if (split <= 0) continue
            if (decode(part.substring(0, split)) == name) {
                return part.substring(split + 1)
            }
        }
        return null
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun decode(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: Exception) {
        value
    }
}

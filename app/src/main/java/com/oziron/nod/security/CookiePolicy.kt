package com.oziron.nod.security

/**
 * Turns Nod's `Set-Cookie` into a session cookie for the WebView.
 *
 * Nod sends its access cookie with `Max-Age=34560000` (400 days). That would leave a bearer
 * cookie unencrypted on disk, so the app keeps only `name=value` and leaves out `Max-Age` and
 * `Expires`. Chromium may still flush session cookies to disk; [SessionCookies] takes care of
 * that.
 */
object CookiePolicy {
    fun sessionCookie(raw: String?): String? {
        if (raw == null) return null
        val nameValue = raw.substringBefore(';').trim()
        if (!nameValue.contains('=')) return null
        return "$nameValue; Path=/; Secure; HttpOnly; SameSite=Strict"
    }
}

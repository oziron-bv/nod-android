package com.oziron.nod.security

import android.webkit.CookieManager

/**
 * Keeps the Nod session cookie off the disk.
 *
 * Chromium stores WebView cookies in an SQLite database and may flush session cookies to it as
 * well, so "it only lives in memory" cannot be relied on. Therefore:
 *
 *  - [setSessionCookie] clears all cookies first and then sets the Nod cookie, without
 *    flushing;
 *  - [purge] clears all cookies and flushes. The app does this on start and when it leaves the
 *    screen, and signs in again with the stored key on return.
 */
object SessionCookies {

    /** Clears all cookies and flushes, so nothing stays behind on disk. */
    fun purge(onDone: (() -> Unit)? = null) {
        val manager = CookieManager.getInstance()
        manager.setAcceptCookie(true)
        manager.removeAllCookies {
            manager.flush()
            onDone?.invoke()
        }
    }

    /**
     * Replaces the cookie store with exactly one session cookie. The callback of
     * `removeAllCookies` guarantees that an earlier wipe has finished first.
     */
    fun setSessionCookie(origin: String, rawCookie: String?, onDone: () -> Unit) {
        val manager = CookieManager.getInstance()
        manager.setAcceptCookie(true)
        manager.removeAllCookies {
            val cookie = CookiePolicy.sessionCookie(rawCookie)
            if (!cookie.isNullOrEmpty()) {
                manager.setCookie(origin, cookie)
            }
            onDone()
        }
    }
}

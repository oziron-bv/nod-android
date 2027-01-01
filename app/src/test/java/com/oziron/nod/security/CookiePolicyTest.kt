package com.oziron.nod.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nod's persistent cookie becomes a session cookie. */
class CookiePolicyTest {

    @Test
    fun t01_persistentCookieBecomesSessionCookie() {
        val raw = "nod-access-8443=abc123; Path=/; HttpOnly; SameSite=Strict; " +
            "Max-Age=34560000; Secure"
        val cookie = CookiePolicy.sessionCookie(raw)
        assertTrue("Session cookie is missing.", cookie != null)
        assertTrue("Name or value changed.", cookie!!.startsWith("nod-access-8443=abc123"))
        assertFalse("Max-Age was not stripped.", cookie.contains("Max-Age", ignoreCase = true))
        assertFalse("Expires was not stripped.", cookie.contains("Expires", ignoreCase = true))
        assertTrue("Secure is missing.", cookie.contains("Secure"))
        assertTrue("HttpOnly is missing.", cookie.contains("HttpOnly"))
        assertTrue("SameSite=Strict is missing.", cookie.contains("SameSite=Strict"))
    }

    @Test
    fun t02_invalidCookieGivesNull() {
        assertNull(CookiePolicy.sessionCookie(null))
        assertNull(CookiePolicy.sessionCookie("no-pair"))
        assertNull(CookiePolicy.sessionCookie("  "))
    }

    @Test
    fun t03_onlyFirstPairIsKept() {
        val cookie = CookiePolicy.sessionCookie(
            "nod-access-443=xyz; Path=/; Max-Age=999; Domain=example.com"
        )
        assertEquals(
            "nod-access-443=xyz; Path=/; Secure; HttpOnly; SameSite=Strict",
            cookie
        )
    }
}

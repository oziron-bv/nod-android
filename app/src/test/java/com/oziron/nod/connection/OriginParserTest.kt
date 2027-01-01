package com.oziron.nod.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only an exact HTTPS origin is accepted as a server address. */
class OriginParserTest {

    private fun valid(raw: String): ServerOrigin {
        val result = OriginParser.parse(raw)
        assertTrue("Expected valid: $raw, got $result", result is OriginResult.Valid)
        return (result as OriginResult.Valid).origin
    }

    private fun invalid(raw: String): OriginError {
        val result = OriginParser.parse(raw)
        assertTrue("Expected invalid: $raw, got $result", result is OriginResult.Invalid)
        return (result as OriginResult.Invalid).reason
    }

    @Test
    fun t01_httpsWithoutPortUses443() {
        val origin = valid("https://nod.example.com")
        assertEquals("https", origin.scheme)
        assertEquals("nod.example.com", origin.host)
        assertEquals(443, origin.port)
        assertEquals("https://nod.example.com", origin.canonical)
    }

    @Test
    fun t02_httpsKeepsPort() {
        val origin = valid("https://nod.example.com:8443")
        assertEquals(8443, origin.port)
        assertEquals("https://nod.example.com:8443", origin.canonical)
    }

    @Test
    fun t03_onlyRootPathAllowed() {
        val origin = valid("https://nod.example.com/")
        assertEquals("https://nod.example.com", origin.canonical)
    }

    @Test
    fun t04_spacesAndCaseAreNormalised() {
        val origin = valid("  HTTPS://NOD.Example.COM  ")
        assertEquals("https", origin.scheme)
        assertEquals("nod.example.com", origin.host)
    }

    @Test
    fun t05_emptyInput() {
        assertEquals(OriginError.EMPTY, invalid(""))
        assertEquals(OriginError.EMPTY, invalid("   "))
    }

    @Test
    fun t06_notAbsolute() {
        assertEquals(OriginError.NOT_ABSOLUTE, invalid("nod.example.com"))
    }

    @Test
    fun t07_httpRefused() {
        assertEquals(OriginError.UNSUPPORTED_SCHEME, invalid("http://nod.example.com"))
    }

    @Test
    fun t08_userinfoRefused() {
        assertEquals(
            OriginError.HAS_USERINFO,
            invalid("https://user:secret@nod.example.com")
        )
    }

    @Test
    fun t09_pathRefused() {
        assertEquals(OriginError.HAS_PATH, invalid("https://nod.example.com/api"))
    }

    @Test
    fun t10_queryRefused() {
        assertEquals(OriginError.HAS_QUERY, invalid("https://nod.example.com/?x=1"))
    }

    @Test
    fun t11_fragmentRefused() {
        assertEquals(OriginError.HAS_FRAGMENT, invalid("https://nod.example.com/#x"))
    }

    @Test
    fun t12_portTooHigh() {
        assertEquals(OriginError.BAD_PORT, invalid("https://nod.example.com:70000"))
    }

    @Test
    fun t13_portNotANumber() {
        assertEquals(OriginError.BAD_PORT, invalid("https://nod.example.com:abc"))
    }

    @Test
    fun t14_emptyHost() {
        assertEquals(OriginError.BAD_HOST, invalid("https://"))
    }

    @Test
    fun t15_noSuffixMatch() {
        val origin = valid("https://nod.example.com")
        val other = valid("https://nod.example.com.attacker.example")
        assertNotEquals(origin.canonical, other.canonical)
        assertEquals("nod.example.com.attacker.example", other.host)
    }
}

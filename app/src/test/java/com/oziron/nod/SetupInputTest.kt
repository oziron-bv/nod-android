package com.oziron.nod

import org.junit.Assert.assertEquals
import org.junit.Test

/** What people type in the address field. */
class SetupInputTest {

    @Test
    fun t01_missingSchemeBecomesHttps() {
        assertEquals("https://nod.example.com:8443", withScheme(" nod.example.com:8443 "))
    }

    @Test
    fun t02_explicitSchemeIsKept() {
        assertEquals("https://nod.example.com", withScheme("https://nod.example.com"))
        assertEquals("http://nod.example.com", withScheme("http://nod.example.com"))
    }

    @Test
    fun t03_emptyStaysEmpty() {
        assertEquals("", withScheme("  "))
    }
}

package com.oziron.nod.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audio only, and only for the exact server origin. */
class PermissionPolicyTest {

    private val server = "https://nod.example.com"

    @Test
    fun t01_audioFromOwnOrigin() {
        val granted = PermissionPolicy.grantedResources(
            requestedOrigin = server,
            serverOrigin = server,
            requested = setOf(PermissionPolicy.AUDIO)
        )
        assertEquals(setOf(PermissionPolicy.AUDIO), granted)
    }

    @Test
    fun t02_neverCamera() {
        val granted = PermissionPolicy.grantedResources(
            requestedOrigin = server,
            serverOrigin = server,
            requested = setOf(PermissionPolicy.AUDIO, PermissionPolicy.VIDEO)
        )
        assertEquals(setOf(PermissionPolicy.AUDIO), granted)
    }

    @Test
    fun t03_otherOriginGetsNothing() {
        val granted = PermissionPolicy.grantedResources(
            requestedOrigin = "https://attacker.example",
            serverOrigin = server,
            requested = setOf(PermissionPolicy.AUDIO)
        )
        assertTrue(granted.isEmpty())
    }

    @Test
    fun t04_otherPortGetsNothing() {
        val granted = PermissionPolicy.grantedResources(
            requestedOrigin = "https://nod.example.com:8443",
            serverOrigin = server,
            requested = setOf(PermissionPolicy.AUDIO)
        )
        assertTrue(granted.isEmpty())
    }
}

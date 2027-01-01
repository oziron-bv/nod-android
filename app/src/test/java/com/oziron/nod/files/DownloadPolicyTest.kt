package com.oziron.nod.files

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Downloads and blob exports stay within the exact server origin. */
class DownloadPolicyTest {

    private val server = "https://nod.example.com"

    @Test
    fun t01_ownOrigin() {
        assertTrue(DownloadPolicy.isAllowedDownload("https://nod.example.com", server))
        assertTrue(DownloadPolicy.isAllowedDownload("https://nod.example.com/api/download/1", server))
    }

    @Test
    fun t02_blobFromOwnOrigin() {
        assertTrue(
            DownloadPolicy.isAllowedDownload(
                "blob:https://nod.example.com/2f3a-export",
                server
            )
        )
    }

    @Test
    fun t03_otherHost() {
        assertFalse(DownloadPolicy.isAllowedDownload("https://attacker.example/x", server))
        assertFalse(DownloadPolicy.isAllowedDownload("https://nod.example.com.attacker.example/x", server))
    }

    @Test
    fun t04_otherPort() {
        assertFalse(DownloadPolicy.isAllowedDownload("https://nod.example.com:8443/x", server))
    }

    @Test
    fun t05_noHttpOrOtherScheme() {
        assertFalse(DownloadPolicy.isAllowedDownload("http://nod.example.com/x", server))
        assertFalse(DownloadPolicy.isAllowedDownload("javascript:alert(1)", server))
        assertFalse(DownloadPolicy.isAllowedDownload("file:///etc/passwd", server))
    }

    @Test
    fun t06_blobFromOtherOrigin() {
        assertFalse(DownloadPolicy.isAllowedDownload("blob:https://attacker.example/x", server))
    }
}

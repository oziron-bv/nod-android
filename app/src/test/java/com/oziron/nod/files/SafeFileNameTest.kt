package com.oziron.nod.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A file name can never point outside the chosen destination. */
class SafeFileNameTest {

    @Test
    fun t01_pathIsStripped() {
        assertEquals("passwd", SafeFileName.sanitize("../../etc/passwd"))
        assertEquals("report.pdf", SafeFileName.sanitize("C:\\temp\\report.pdf"))
    }

    @Test
    fun t02_dotsAndSpaces() {
        assertEquals("hidden.txt", SafeFileName.sanitize("  .hidden.txt  "))
    }

    @Test
    fun t03_emptyNameGetsFallback() {
        assertEquals("download", SafeFileName.sanitize(""))
        assertEquals("download", SafeFileName.sanitize("   "))
        assertEquals("file", SafeFileName.sanitize("", fallback = "file"))
    }

    @Test
    fun t04_controlCharactersRemoved() {
        val name = SafeFileName.sanitize("rep\u0000ort.pdf")
        assertFalse(name.contains('\u0000'))
        assertEquals("report.pdf", name)
    }

    @Test
    fun t05_lengthIsLimited() {
        val name = SafeFileName.sanitize("a".repeat(500))
        assertTrue("Name too long: ${name.length}", name.length <= 200)
        assertTrue(name.isNotEmpty())
    }

    @Test
    fun t06_ordinaryNameIsKept() {
        assertEquals("summary-2026.pdf", SafeFileName.sanitize("summary-2026.pdf"))
    }
}

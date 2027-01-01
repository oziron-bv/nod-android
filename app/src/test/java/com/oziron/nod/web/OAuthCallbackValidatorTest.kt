package com.oziron.nod.web

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A missing or different state is never valid. */
class OAuthCallbackValidatorTest {

    @Test
    fun t01_equalStateIsValid() {
        assertTrue(OAuthCallbackValidator.matches("abc123", "abc123"))
    }

    @Test
    fun t02_differentStateIsInvalid() {
        assertFalse(OAuthCallbackValidator.matches("abc123", "abc124"))
    }

    @Test
    fun t03_missingOrEmptyIsInvalid() {
        assertFalse(OAuthCallbackValidator.matches(null, "abc123"))
        assertFalse(OAuthCallbackValidator.matches("abc123", null))
        assertFalse(OAuthCallbackValidator.matches("", ""))
        assertFalse(OAuthCallbackValidator.matches("   ", "   "))
    }
}

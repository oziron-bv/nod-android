package com.oziron.nod.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Success, cancelling, wrong state, and no key or cookie in the browser URL. */
class ExternalSignInTest {

    private val signInUrl =
        "https://provider.example/authorize?response_type=code&client_id=nod" +
            "&redirect_uri=nodapp%3A%2F%2Foauth%2Fcallback&state=provider-owned"

    @Test
    fun t01_onlyOwnRedirectGetsAppCallback() {
        assertTrue(ExternalSignIn.wantsAppCallback(signInUrl))
        assertFalse(
            ExternalSignIn.wantsAppCallback(
                "https://provider.example/authorize?redirect_uri=https%3A%2F%2Fserver.example%2Fcb"
            )
        )
        assertFalse(ExternalSignIn.wantsAppCallback("https://provider.example/authorize"))
    }

    @Test
    fun t02_prepareSetsFreshStateWithoutSecrets() {
        val launch = ExternalSignIn.prepare(signInUrl, "https://server.example/")
        assertEquals(64, launch.state.length)
        assertTrue("The launch URL lacks the fresh state.", launch.url.contains("state=" + launch.state))
        assertTrue("The redirect to the app must be kept.", launch.url.contains("redirect_uri="))
        assertFalse("The old provider state must be gone.", launch.url.contains("provider-owned"))
        assertFalse("The launch URL must not contain a token.", launch.url.contains("token"))
        assertFalse("The launch URL must not contain a cookie.", launch.url.contains("cookie"))
        assertEquals("https://server.example/", launch.originalUrl)
    }

    @Test
    fun t03_success() {
        val launch = ExternalSignIn.prepare(signInUrl, "https://server.example/")
        assertEquals(
            ExternalSignIn.Outcome.SUCCESS,
            ExternalSignIn.outcome(
                "nodapp://oauth/callback?code=synthetic&state=${launch.state}",
                launch.state
            )
        )
    }

    @Test
    fun t04_cancelled() {
        val launch = ExternalSignIn.prepare(signInUrl, "https://server.example/")
        assertEquals(
            ExternalSignIn.Outcome.CANCELLED,
            ExternalSignIn.outcome(
                "nodapp://oauth/callback?error=access_denied&state=${launch.state}",
                launch.state
            )
        )
    }

    @Test
    fun t05_wrongStateIsNeverSuccess() {
        val launch = ExternalSignIn.prepare(signInUrl, "https://server.example/")
        assertEquals(
            ExternalSignIn.Outcome.INVALID_STATE,
            ExternalSignIn.outcome("nodapp://oauth/callback?code=synthetic&state=wrong", launch.state)
        )
        assertEquals(
            ExternalSignIn.Outcome.INVALID_STATE,
            ExternalSignIn.outcome("nodapp://oauth/callback?code=synthetic", launch.state)
        )
        assertEquals(
            ExternalSignIn.Outcome.INVALID_STATE,
            ExternalSignIn.outcome("nodapp://oauth/callback?code=synthetic&state=", launch.state)
        )
    }

    @Test
    fun t06_otherCallbackIsIgnored() {
        assertEquals(
            ExternalSignIn.Outcome.IGNORED,
            ExternalSignIn.outcome("https://evil.example/callback?state=x", "x")
        )
    }
}

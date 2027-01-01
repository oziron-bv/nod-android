package com.oziron.nod.web

import org.junit.Assert.assertEquals
import org.junit.Test

/** Only the exact server origin loads inside the app. */
class NavigationPolicyTest {

    private val server = "https://nod.example.com"

    @Test
    fun t01_ownOriginInWebView() {
        assertEquals(
            NavigationDecision.ALLOW_IN_WEBVIEW,
            NavigationPolicy.decide(server, "https://nod.example.com/chat?x=1", true)
        )
    }

    @Test
    fun t02_otherHttpsGoesToBrowser() {
        assertEquals(
            NavigationDecision.OPEN_EXTERNAL,
            NavigationPolicy.decide(server, "https://login.example/oauth", true)
        )
    }

    @Test
    fun t03_otherSubresourceIsBlocked() {
        assertEquals(
            NavigationDecision.BLOCK,
            NavigationPolicy.decide(server, "https://cdn.example/app.js", false)
        )
    }

    @Test
    fun t04_otherPortIsBlocked() {
        assertEquals(
            NavigationDecision.BLOCK,
            NavigationPolicy.decide(server, "https://nod.example.com:8443/x", false)
        )
    }

    @Test
    fun t05_unsafeSchemesAreBlocked() {
        assertEquals(NavigationDecision.BLOCK, NavigationPolicy.decide(server, "http://nod.example.com/x", true))
        assertEquals(NavigationDecision.BLOCK, NavigationPolicy.decide(server, "javascript:alert(1)", true))
        assertEquals(NavigationDecision.BLOCK, NavigationPolicy.decide(server, "file:///etc/passwd", true))
        assertEquals(NavigationDecision.BLOCK, NavigationPolicy.decide(server, "intent://x#Intent;end", true))
    }

    @Test
    fun t06_suffixIsNoMatch() {
        assertEquals(
            NavigationDecision.BLOCK,
            NavigationPolicy.decide(server, "https://nod.example.com.attacker.example/x", false)
        )
    }
}

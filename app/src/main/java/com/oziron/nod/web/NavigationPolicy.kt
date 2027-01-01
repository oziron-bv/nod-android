package com.oziron.nod.web

import com.oziron.nod.connection.OriginSupport

enum class NavigationDecision {
    ALLOW_IN_WEBVIEW,
    OPEN_EXTERNAL,
    BLOCK
}

/**
 * The WebView only shows the exact server origin. Other https pages open in the system browser
 * and everything else is blocked.
 */
object NavigationPolicy {
    fun decide(
        serverOrigin: String,
        targetUrl: String,
        isMainFrame: Boolean
    ): NavigationDecision {
        val server = OriginSupport.normalize(serverOrigin)
        val origin = OriginSupport.originOfHttpsUrl(targetUrl)
            ?: return NavigationDecision.BLOCK
        if (origin == server) return NavigationDecision.ALLOW_IN_WEBVIEW
        return if (isMainFrame) NavigationDecision.OPEN_EXTERNAL else NavigationDecision.BLOCK
    }
}

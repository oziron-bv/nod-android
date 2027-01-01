package com.oziron.nod

import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice

/**
 * Connection helpers for the emulator tests.
 *
 * The CI emulator is slow: a page can take tens of seconds, a tap can land next to a button
 * while the keyboard animates, and the emulated network sometimes drops a connection. So this
 * helper waits generously, taps again while the app has not reacted, and retries only on a
 * *temporary* network error, as the app itself advises. Any other error stops right away, and
 * the expected text must really appear.
 */
object ConnectHelper {

    /** Generous limit for one page on a busy CI emulator. */
    const val PAGE_TIMEOUT_MS = 60_000L

    /** How long one tap gets before tapping again. */
    private const val REACTION_TIMEOUT_MS = 8_000L

    private const val POLL_MS = 500L

    /** The app ignores double taps, so a few attempts are enough. */
    private const val MAX_ATTEMPTS = 3

    /**
     * Taps through [tap] until [text] is visible, in the page or in the app itself. The first tap must succeed; later ones are
     * best effort, because the button disappears as soon as the page opens.
     */
    fun tapUntilText(
        device: UiDevice,
        text: String,
        timeoutMs: Long = PAGE_TIMEOUT_MS,
        tap: () -> Unit
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        var attempts = 0
        var lastError: String? = null
        while (System.currentTimeMillis() < deadline) {
            if (attempts < MAX_ATTEMPTS) {
                if (attempts == 0) tap() else runCatching { tap() }
                attempts++
            }
            val reaction = System.currentTimeMillis() + REACTION_TIMEOUT_MS
            while (System.currentTimeMillis() < reaction) {
                if (Page.shows(text, 0) || Screen.has(device, By.textContains(text), 0)) {
                    return true
                }
                Thread.sleep(POLL_MS)
            }
            val error = visibleError(device)
            if (error != null) {
                lastError = error
                if (!isTemporary(error)) {
                    println("ConnectHelper: stopped on error: $error")
                    return false
                }
            }
        }
        println(
            "ConnectHelper: '$text' not visible after $timeoutMs ms and $attempts tap(s); " +
                "last error: ${lastError ?: "none"}"
        )
        return false
    }

    /** The error message the app is showing, or null. */
    private fun visibleError(device: UiDevice): String? =
        device.findObject(By.textContains("failed"))?.text

    /** Errors that pass by themselves on an overloaded emulator. */
    private fun isTemporary(error: String): Boolean =
        error.contains("unreachable") || error.contains("unknown error")
}

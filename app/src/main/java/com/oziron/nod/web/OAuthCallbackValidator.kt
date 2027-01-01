package com.oziron.nod.web

/** A callback only counts if it returns the non-empty state the app expected. */
object OAuthCallbackValidator {
    fun matches(expectedState: String?, returnedState: String?): Boolean {
        if (expectedState.isNullOrBlank() || returnedState.isNullOrBlank()) return false
        return expectedState == returnedState
    }
}

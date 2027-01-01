package com.oziron.nod.security

import com.oziron.nod.connection.OriginSupport

/**
 * Grants audio only, and only if the requesting origin is exactly the connected server. Camera
 * and other resources are never granted.
 */
object PermissionPolicy {
    const val AUDIO = "android.webkit.resource.AUDIO_CAPTURE"
    const val VIDEO = "android.webkit.resource.VIDEO_CAPTURE"

    fun grantedResources(
        requestedOrigin: String,
        serverOrigin: String,
        requested: Set<String>
    ): Set<String> {
        if (OriginSupport.normalize(requestedOrigin) != OriginSupport.normalize(serverOrigin)) {
            return emptySet()
        }
        return requested.filter { it == AUDIO }.toSet()
    }
}

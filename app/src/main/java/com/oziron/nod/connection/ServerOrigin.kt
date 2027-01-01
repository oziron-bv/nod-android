package com.oziron.nod.connection

/**
 * A normalised server origin. HTTPS only; [canonical] is the exact value the app compares
 * navigation and Origin headers with.
 */
data class ServerOrigin(
    val scheme: String,
    val host: String,
    val port: Int,
    val canonical: String
)

sealed interface OriginResult {
    data class Valid(val origin: ServerOrigin) : OriginResult
    data class Invalid(val reason: OriginError) : OriginResult
}

enum class OriginError {
    EMPTY,
    NOT_ABSOLUTE,
    UNSUPPORTED_SCHEME,
    HAS_USERINFO,
    HAS_QUERY,
    HAS_FRAGMENT,
    HAS_PATH,
    BAD_HOST,
    BAD_PORT
}

/**
 * Strict origin parser: an absolute HTTPS origin without userinfo, query, fragment or path
 * (other than "/"), with a lower-case host and the effective port (443 if missing).
 */
object OriginParser {
    fun parse(raw: String): OriginResult {
        val s = raw.trim()
        if (s.isEmpty()) return OriginResult.Invalid(OriginError.EMPTY)

        val sep = s.indexOf("://")
        if (sep <= 0) return OriginResult.Invalid(OriginError.NOT_ABSOLUTE)

        val scheme = s.substring(0, sep).lowercase()
        if (scheme != "https") return OriginResult.Invalid(OriginError.UNSUPPORTED_SCHEME)

        val rest = s.substring(sep + 3)
        if (rest.contains('#')) return OriginResult.Invalid(OriginError.HAS_FRAGMENT)
        if (rest.contains('?')) return OriginResult.Invalid(OriginError.HAS_QUERY)

        val slash = rest.indexOf('/')
        val authority: String
        if (slash >= 0) {
            authority = rest.substring(0, slash)
            val path = rest.substring(slash)
            if (path != "/") return OriginResult.Invalid(OriginError.HAS_PATH)
        } else {
            authority = rest
        }

        if (authority.contains('@')) return OriginResult.Invalid(OriginError.HAS_USERINFO)

        val hostPort = OriginSupport.splitAuthority(authority)
            ?: return OriginResult.Invalid(
                if (authority.isEmpty()) OriginError.BAD_HOST else OriginError.BAD_PORT
            )
        val host = hostPort.first
        val port = hostPort.second
        if (!OriginSupport.validHost(host)) return OriginResult.Invalid(OriginError.BAD_HOST)

        val canonical = OriginSupport.canonicalFor(host, port)
        return OriginResult.Valid(ServerOrigin("https", host, port, canonical))
    }
}

/**
 * Helpers for comparing origins. An origin is scheme + host + effective port; path, query and
 * fragment do not count.
 */
internal object OriginSupport {
    private val HOST_PATTERN = Regex("^[a-z0-9._-]+$")

    fun canonicalFor(host: String, port: Int): String {
        val h = host.lowercase()
        return if (port == 443) "https://$h" else "https://$h:$port"
    }

    /** Splits "host[:port]" into a lower-case host and the effective port. */
    fun splitAuthority(authority: String): Pair<String, Int>? {
        if (authority.isEmpty()) return null
        if (authority.contains('@')) return null
        if (authority.startsWith("[")) {
            val end = authority.indexOf(']')
            if (end <= 1) return null
            val host = authority.substring(1, end)
            val after = authority.substring(end + 1)
            val port = when {
                after.isEmpty() -> 443
                after.startsWith(":") -> after.substring(1).toIntOrNull() ?: return null
                else -> return null
            }
            if (port !in 1..65535) return null
            return "[" + host.lowercase() + "]" to port
        }
        val colon = authority.lastIndexOf(':')
        val host: String
        val port: Int
        if (colon >= 0) {
            host = authority.substring(0, colon)
            port = authority.substring(colon + 1).toIntOrNull() ?: return null
        } else {
            host = authority
            port = 443
        }
        if (host.isEmpty()) return null
        if (port !in 1..65535) return null
        return host.lowercase() to port
    }

    fun validHost(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        if (host.startsWith("[")) return host.endsWith("]")
        if (host.startsWith(".") || host.endsWith(".")) return false
        return HOST_PATTERN.matches(host)
    }

    /** Normalises a canonical origin; returns the input if it is not valid. */
    fun normalize(canonical: String): String {
        val result = OriginParser.parse(canonical)
        return if (result is OriginResult.Valid) result.origin.canonical else canonical.trim().trimEnd('/')
    }

    /**
     * The normalised HTTPS origin of a full URL, or null if the URL is not absolute https or
     * contains userinfo.
     */
    fun originOfHttpsUrl(url: String): String? {
        val s = url.trim()
        val sep = s.indexOf("://")
        if (sep <= 0) return null
        if (s.substring(0, sep).lowercase() != "https") return null
        val withoutFragment = s.substring(sep + 3).substringBefore('#')
        val withoutQuery = withoutFragment.substringBefore('?')
        val authority = withoutQuery.substringBefore('/')
        if (authority.isEmpty() || authority.contains('@')) return null
        val hostPort = splitAuthority(authority) ?: return null
        if (!validHost(hostPort.first)) return null
        return canonicalFor(hostPort.first, hostPort.second)
    }
}

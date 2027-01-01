package com.oziron.nod.files

/**
 * Makes a safe file name: no path, no "..", no control characters, limited in length and never
 * empty.
 */
object SafeFileName {
    fun sanitize(proposed: String, fallback: String = "download"): String {
        val printable = proposed.filter { it.code >= 0x20 && it.code != 0x7F }
        val slashed = printable.replace('\\', '/')
        var name = slashed.substringAfterLast('/')
        name = name.trim().trimStart('.')
        name = name.trimEnd('.', ' ')
        name = name.trim()
        if (name.isEmpty()) {
            val safe = fallback.trim().ifEmpty { "download" }
            return safe.let { if (it.length > 200) it.take(200) else it }
        }
        if (name.length > 200) {
            val dot = name.lastIndexOf('.')
            name = if (dot in 1 until name.length - 1 && name.length - dot <= 20) {
                val ext = name.substring(dot)
                name.substring(0, dot).take(200 - ext.length) + ext
            } else {
                name.take(200)
            }
        }
        return name
    }
}

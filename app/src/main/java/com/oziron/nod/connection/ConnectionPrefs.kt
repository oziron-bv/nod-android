package com.oziron.nod.connection

import android.content.Context

/**
 * Non-secret settings: the chosen server origin. The access key never goes here; it lives in
 * [com.oziron.nod.security.SecretStore].
 */
object ConnectionPrefs {
    const val FILE = "nod_connection"
    private const val KEY_ORIGIN = "origin"

    fun loadOrigin(context: Context): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_ORIGIN, null)

    fun saveOrigin(context: Context, origin: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit().putString(KEY_ORIGIN, origin).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().apply()
    }
}

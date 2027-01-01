package com.oziron.nod

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oziron.nod.security.SecretStores
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The access key is only stored encrypted, survives a new store instance and is gone after
 * clear().
 */
@RunWith(AndroidJUnit4::class)
class SecretStoreTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val token = "synthetic-" + UUID.randomUUID()

    @After
    fun cleanUp() {
        SecretStores.tokenStore(context).clear()
    }

    @Test
    fun t01_keySurvivesNewInstance() {
        SecretStores.tokenStore(context).saveToken(token)
        assertEquals(token, SecretStores.tokenStore(context).loadToken())
    }

    @Test
    fun t02_keyIsNotReadableInStorage() {
        SecretStores.tokenStore(context).saveToken(token)
        val needle = token.toByteArray(Charsets.UTF_8)
        assertFalse(
            "Key is readable in filesDir.",
            containsBytes(context.filesDir, needle)
        )
        assertFalse(
            "Key is readable in cacheDir.",
            containsBytes(context.cacheDir, needle)
        )
    }

    @Test
    fun t03_clearRemovesKey() {
        val store = SecretStores.tokenStore(context)
        store.saveToken(token)
        store.clear()
        assertNull(store.loadToken())
    }

    private fun containsBytes(dir: File, needle: ByteArray): Boolean {
        if (dir.isFile) return dir.readBytes().findIndex(needle) >= 0
        val children = dir.listFiles() ?: return false
        return children.any { containsBytes(it, needle) }
    }

    private fun ByteArray.findIndex(needle: ByteArray): Int {
        if (needle.isEmpty() || needle.size > size) return -1
        outer@ for (i in 0..(size - needle.size)) {
            for (j in needle.indices) {
                if (this[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}

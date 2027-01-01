package com.oziron.nod.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebViewDatabase
import com.oziron.nod.connection.ConnectionPrefs
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Stores the access key, encrypted with an Android Keystore key, in app-private storage. */
interface SecretStore {
    fun saveToken(token: String)
    fun loadToken(): String?
    fun clear()
}

private const val KEYSTORE = "AndroidKeyStore"
private const val ALIAS = "nod_token_key"
private const val FILE_NAME = "nod_token.bin"
private const val GCM_TAG_BITS = 128

object SecretStores {
    fun tokenStore(context: Context): SecretStore =
        KeystoreTokenStore(context.applicationContext)

    /**
     * Removes the key, the chosen server and the whole WebView session (cookies, web storage,
     * form and auth data).
     */
    fun wipeSession(context: Context) {
        tokenStore(context).clear()
        ConnectionPrefs.clear(context)
        val cookieManager = CookieManager.getInstance()
        cookieManager.removeAllCookies(null)
        cookieManager.flush()
        runCatching { WebStorage.getInstance().deleteAllData() }
        runCatching { WebViewDatabase.getInstance(context).clearFormData() }
        runCatching { WebViewDatabase.getInstance(context).clearHttpAuthUsernamePassword() }
    }
}

private fun nodKey(): SecretKey {
    val keyStore = KeyStore.getInstance(KEYSTORE)
    keyStore.load(null)
    (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
    generator.init(
        KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
    )
    return generator.generateKey()
}

private class KeystoreTokenStore(context: Context) : SecretStore {
    private val file = File(context.filesDir, FILE_NAME)

    override fun saveToken(token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, nodKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        val out = ByteArrayOutputStream()
        out.write(iv.size)
        out.write(iv)
        out.write(ciphertext)
        file.writeBytes(out.toByteArray())
    }

    override fun loadToken(): String? {
        if (!file.exists()) return null
        return runCatching {
            val bytes = file.readBytes()
            if (bytes.size < 2) return null
            val ivLength = bytes[0].toInt() and 0xFF
            if (ivLength == 0 || bytes.size <= 1 + ivLength) return null
            val iv = bytes.copyOfRange(1, 1 + ivLength)
            val ciphertext = bytes.copyOfRange(1 + ivLength, bytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, nodKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    override fun clear() {
        runCatching { file.delete() }
    }
}

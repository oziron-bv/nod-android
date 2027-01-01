package com.oziron.nod

import android.content.Context
import android.webkit.CookieManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oziron.nod.security.SecretStores
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Changing the server removes both the stored key and the Nod session cookie. */
@RunWith(AndroidJUnit4::class)
class SessionWipeTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @After
    fun cleanUp() {
        SecretStores.wipeSession(context)
    }

    @Test
    fun t01_wipeRemovesKeyAndCookie() {
        val store = SecretStores.tokenStore(context)
        store.saveToken("synthetic-" + System.nanoTime())

        val manager = CookieManager.getInstance()
        manager.setAcceptCookie(true)
        manager.setCookie("https://nod.example.com", "nod_session=synthetic")
        manager.flush()

        SecretStores.wipeSession(context)

        assertNull("Key is still there.", store.loadToken())
        assertNull(
            "Session cookie is still there.",
            manager.getCookie("https://nod.example.com")
        )
    }
}

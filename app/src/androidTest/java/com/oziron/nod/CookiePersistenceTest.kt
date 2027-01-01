package com.oziron.nod

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.webkit.CookieManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.oziron.nod.security.SessionCookies
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Looks inside the real WebView cookie store: after [SessionCookies.purge] the Nod cookie is
 * gone from memory and from the SQLite file on disk.
 */
@RunWith(AndroidJUnit4::class)
class CookiePersistenceTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val origin = "https://nod.example.com"

    @After
    fun cleanUp() {
        purgeAll()
    }

    @Test
    fun t01_cookieIsNotOnDiskAfterPurge() {
        val cookieName = "nod_session_" + UUID.randomUUID().toString().replace("-", "")
        // A persistent cookie like Nod sends it, flushed to disk right away.
        setCookie("$cookieName=synthetic")
        assertTrue(
            "Precondition: the cookie has to be on disk first.",
            storeContains(cookieName)
        )

        // The same purge the app runs on start and when it leaves the screen.
        purgeAll()

        assertNull(
            "Cookie is still in memory.",
            CookieManager.getInstance().getCookie(origin)?.takeIf { it.contains(cookieName) }
        )
        assertTrue(
            "Cookie is still in the store on disk: $cookieName",
            !storeContains(cookieName)
        )
    }

    private fun setCookie(value: String) {
        val latch = CountDownLatch(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val manager = CookieManager.getInstance()
            manager.setAcceptCookie(true)
            manager.setCookie(origin, "$value; Path=/; Max-Age=34560000; Secure")
            manager.flush()
            latch.countDown()
        }
        latch.await(10, TimeUnit.SECONDS)
    }

    private fun purgeAll() {
        val latch = CountDownLatch(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            SessionCookies.purge { latch.countDown() }
        }
        latch.await(10, TimeUnit.SECONDS)
    }

    /** Finds the WebView cookie store and counts rows with this cookie name. */
    private fun storeContains(name: String): Boolean {
        val db = findCookieDatabase() ?: return false
        repeat(5) {
            runCatching {
                SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READONLY).use { sqlite ->
                    sqlite.rawQuery(
                        "SELECT COUNT(*) FROM cookies WHERE name = ?",
                        arrayOf(name)
                    ).use { cursor ->
                        if (cursor.moveToFirst()) {
                            return cursor.getInt(0) > 0
                        }
                    }
                }
            }
            Thread.sleep(200)
        }
        return false
    }

    private fun findCookieDatabase(): File? {
        val candidates = mutableListOf<File>()
        runCatching { context.getDir("webview", Context.MODE_PRIVATE) }
            .getOrNull()
            ?.let { collect(it, candidates) }
        runCatching { File(context.dataDir, "app_webview") }
            .getOrNull()
            ?.let { collect(it, candidates) }
        val databases = candidates.filter {
            it.name == "Cookies" || (it.name.startsWith("Cookies") &&
                !it.name.endsWith("-journal") && !it.name.endsWith("-wal") &&
                !it.name.endsWith("-shm"))
        }
        return databases.firstOrNull { it.name == "Cookies" } ?: databases.firstOrNull()
    }

    private fun collect(dir: File, out: MutableList<File>) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) collect(child, out) else out.add(child)
        }
    }
}

package com.oziron.nod

import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.oziron.nod.files.BlobExporter
import com.oziron.nod.security.SecretStores
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Exports a real browser Blob (`new Blob([...])` inside the WebView) through the app's own
 * `BlobExporter`. This covers the whole chain: fetch in the page, chunks, decode, write.
 * JavaScript and Kotlin build the bytes with the same formula.
 */
@RunWith(AndroidJUnit4::class)
class BlobExportTest {

    private val origin: String
        get() = InstrumentationRegistry.getArguments().getString("nodOrigin").orEmpty()

    private val instrumentation
        get() = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val cleanStart: ExternalResource = object : ExternalResource() {
        override fun before() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            SecretStores.wipeSession(context)
            val manager = CookieManager.getInstance()
            manager.removeAllCookies(null)
            manager.flush()
        }
    }

    private fun expectedBytes(count: Int): ByteArray =
        ByteArray(count) { i -> ((i * 31 + 7) and 0xFF).toByte() }

    private fun evalJs(web: WebView, script: String): String? {
        val box = AtomicReference<String?>(null)
        val done = CountDownLatch(1)
        instrumentation.runOnMainSync {
            web.evaluateJavascript(script) { value ->
                box.set(value)
                done.countDown()
            }
        }
        done.await(10, TimeUnit.SECONDS)
        return box.get()
    }

    private fun waitForBlobUrl(web: WebView): String {
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline) {
            val raw = evalJs(web, "window.__nodTestBlob || ''")
            val url = raw?.trim()?.trim('"').orEmpty()
            if (url.startsWith("blob:")) return url
            Thread.sleep(200)
        }
        return ""
    }

    @Test
    fun t01_realBlobExportIsByteIdentical() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank())
        val count = 700_000
        val expected = expectedBytes(count)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val webRef = AtomicReference<WebView?>(null)
            scenario.onActivity { activity ->
                val web = WebView(activity)
                web.settings.javaScriptEnabled = true
                web.settings.domStorageEnabled = true
                val root = activity.findViewById<ViewGroup>(android.R.id.content)
                root.addView(
                    web,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                web.loadUrl("$origin/blob-test")
                webRef.set(web)
            }
            val web = webRef.get()!!
            val blobUrl = waitForBlobUrl(web)
            assertTrue("No real blob URL in the WebView.", blobUrl.startsWith("blob:"))

            val target = File(instrumentation.targetContext.cacheDir, "blob-export.bin")
            target.delete()

            val done = CountDownLatch(1)
            val succeeded = AtomicReference(false)
            instrumentation.runOnMainSync {
                BlobExporter.export(web, blobUrl, FileOutputStream(target)) { ok ->
                    succeeded.set(ok)
                    done.countDown()
                }
            }
            assertTrue(
                "Blob export did not finish (${target.length()} of ${expected.size} bytes).",
                done.await(120, TimeUnit.SECONDS)
            )
            assertTrue("Blob export reported an error.", succeeded.get())
            assertArrayEquals(
                "Exported blob differs from the source.",
                expected,
                target.readBytes()
            )
            target.delete()
        }
    }

    @Test
    fun t02_failedBlobReportsError() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank())
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val webRef = AtomicReference<WebView?>(null)
            scenario.onActivity { activity ->
                val web = WebView(activity)
                web.settings.javaScriptEnabled = true
                val root = activity.findViewById<ViewGroup>(android.R.id.content)
                root.addView(web, ViewGroup.LayoutParams(1, 1))
                web.loadUrl("$origin/blob-test")
                webRef.set(web)
            }
            val web = webRef.get()!!

            val target = File(instrumentation.targetContext.cacheDir, "blob-error.bin")
            target.delete()
            val done = CountDownLatch(1)
            val succeeded = AtomicReference(true)
            instrumentation.runOnMainSync {
                BlobExporter.export(
                    web,
                    "blob:$origin/does-not-exist",
                    FileOutputStream(target)
                ) { ok ->
                    succeeded.set(ok)
                    done.countDown()
                }
            }
            assertTrue("A failed blob export did not finish.", done.await(30, TimeUnit.SECONDS))
            assertTrue("A failed blob export reported success.", !succeeded.get())
            target.delete()
        }
    }
}

package com.oziron.nod

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.UiDevice
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Reads the page inside the app's own WebView and taps on it.
 *
 * The accessibility tree of a WebView is filled in late, and on a busy emulator sometimes not at
 * all, although the page is on screen. So the text comes from the page itself, and only counts
 * while the app is in front with the WebView visible. Taps are real touches on the screen.
 */
object Page {

    private const val POLL_MS = 300L
    private const val ANSWER_MS = 5_000L

    /** Waits until the page on screen shows [text]. */
    fun shows(text: String, timeoutMs: Long): Boolean = line(text, timeoutMs) != null

    /** The first line of the page on screen that contains [text], or null. */
    fun line(text: String, timeoutMs: Long = 0): String? =
        waitFor(timeoutMs) { visibleText()?.lines()?.firstOrNull { text in it }?.trim() }

    /** Touches the link or button with exactly this [label]. */
    fun tap(device: UiDevice, label: String, timeoutMs: Long): Boolean {
        val point = waitFor(timeoutMs) { locate(label) } ?: return false
        return device.click(point.first, point.second)
    }

    /** All text on the page, or null when no page is on screen. */
    fun visibleText(): String? = ask("document.body ? document.body.innerText : null") as? String

    private fun locate(label: String): Pair<Int, Int>? {
        val script = """
            (function () {
              var found = Array.from(document.querySelectorAll('a,button')).find(function (e) {
                return e.textContent.trim() === ${JSONObject.quote(label)};
              });
              if (!found) return null;
              found.scrollIntoView({block: 'center'});
              var r = found.getBoundingClientRect();
              if (!r.width || !r.height) return null;
              var d = window.devicePixelRatio;
              return [(r.left + r.width / 2) * d, (r.top + r.height / 2) * d];
            })()
        """.trimIndent()
        val spot = ask(script) as? JSONArray ?: return null
        val corner = onMain {
            webView()?.let { web -> IntArray(2).also(web::getLocationOnScreen) }
        } ?: return null
        return Pair(corner[0] + spot.getInt(0), corner[1] + spot.getInt(1))
    }

    private fun ask(script: String): Any? {
        val answer = AtomicReference<String?>()
        val done = CountDownLatch(1)
        onMain {
            val web = webView()
            if (web == null) {
                done.countDown()
            } else {
                web.evaluateJavascript(script) {
                    answer.set(it)
                    done.countDown()
                }
            }
        }
        if (!done.await(ANSWER_MS, TimeUnit.MILLISECONDS)) return null
        return answer.get()?.let { JSONTokener(it).nextValue() }?.takeUnless { it == JSONObject.NULL }
    }

    /** The WebView, only while the app is in front and the WebView is visible. Main thread only. */
    private fun webView(): WebView? =
        ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
            .filterIsInstance<MainActivity>()
            .firstNotNullOfOrNull { find(it.window.decorView) }
            ?.takeIf { it.isShown && it.width > 0 && it.height > 0 }

    private fun find(view: View): WebView? = when (view) {
        is WebView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun <T> onMain(block: () -> T): T? {
        val result = AtomicReference<T?>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result.set(block()) }
        return result.get()
    }

    private fun <T : Any> waitFor(timeoutMs: Long, look: () -> T?): T? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            look()?.let { return it }
            if (System.currentTimeMillis() >= deadline) return null
            Thread.sleep(POLL_MS)
        }
    }
}

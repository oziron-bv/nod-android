package com.oziron.nod

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2

/**
 * Looks for something on screen without trusting the accessibility cache.
 *
 * After a page change inside a WebView, UiAutomator can keep seeing the old content for as long
 * as you wait, even though the new page is plainly there. So the cache is cleared between tries.
 */
object Screen {

    private const val POLL_MS = 500L

    fun find(device: UiDevice, selector: BySelector, timeoutMs: Long): UiObject2? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            runCatching { device.findObject(selector) }.getOrNull()?.let { return it }
            if (System.currentTimeMillis() >= deadline) return null
            Thread.sleep(POLL_MS)
            clearCache()
        }
    }

    fun has(device: UiDevice, selector: BySelector, timeoutMs: Long): Boolean =
        find(device, selector, timeoutMs) != null

    private fun clearCache() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.clearCache()
        }
    }
}

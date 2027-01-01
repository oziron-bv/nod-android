package com.oziron.nod

import android.webkit.CookieManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.oziron.nod.security.SecretStores
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

/** Back first walks through the WebView history and only then closes the app. */
@RunWith(AndroidJUnit4::class)
class BackNavigationTest {

    private val origin: String
        get() = InstrumentationRegistry.getArguments().getString("nodOrigin").orEmpty()

    private val token: String
        get() = InstrumentationRegistry.getArguments().getString("nodToken").orEmpty()

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @get:Rule(order = 0)
    val cleanStart: ExternalResource = object : ExternalResource() {
        override fun before() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            SecretStores.wipeSession(context)
            val manager = CookieManager.getInstance()
            manager.removeAllCookies(null)
            manager.flush()
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule(order = 2)
    val report = ScreenReport()

    @Test
    fun t01_backFollowsHistoryThenCloses() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        compose.onNodeWithContentDescription("Server address").performTextInput(origin)
        compose.onNodeWithContentDescription("Access key").performTextInput(token)
        assertTrue(
            "First Nod page is not visible.",
            ConnectHelper.tapUntilText(device, "NOD-FIXTURE-OK") {
                compose.onNodeWithContentDescription("Connect").performClick()
            }
        )

        val link = device.wait(Until.findObject(By.textContains("page 2")), 30_000)
        assertTrue("Link to the second page not found.", link != null)
        link.click()
        assertTrue(
            "Second page is not visible after the tap.",
            device.wait(Until.hasObject(By.textContains("PAGE-2-OK")), 60_000)
        )

        device.pressBack()
        assertTrue(
            "Back did not return to the first page.",
            device.wait(Until.hasObject(By.textContains("NOD-FIXTURE-OK")), 60_000)
        )

        val activityRef = compose.activity
        device.pressBack()
        var closed = activityRef.isFinishing
        var attempt = 0
        while (!closed && attempt < 50) {
            Thread.sleep(100)
            closed = activityRef.isFinishing
            attempt++
        }
        assertTrue("Back did not close the app on the first page.", closed)
    }
}

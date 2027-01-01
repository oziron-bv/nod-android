package com.oziron.nod

import android.webkit.CookieManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.oziron.nod.security.SecretStores
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

/**
 * The user enters a server and a key: a valid key shows the Nod page and an invalid key gives a
 * clear message. Server and key come from instrumentation arguments, never from the repository.
 */
@RunWith(AndroidJUnit4::class)
class SetupFlowContractTest {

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
    fun t01_connectsAndShowsNod() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        compose.onNodeWithContentDescription("Server address").performTextInput(origin)
        compose.onNodeWithContentDescription("Access key").performTextInput(token)
        val visible = ConnectHelper.tapUntilText(device, "NOD-FIXTURE-OK") {
            compose.onNodeWithContentDescription("Connect").performClick()
        }
        assertTrue("Nod page is not visible in the WebView.", visible)
    }

    @Test
    fun t02_invalidKeyShowsError() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        compose.onNodeWithContentDescription("Server address").performTextInput(origin)
        compose.onNodeWithContentDescription("Access key")
            .performTextInput("invalid-" + System.nanoTime())
        val error = ConnectHelper.tapUntilText(device, "Connection failed") {
            compose.onNodeWithContentDescription("Connect").performClick()
        }
        assertTrue("Clear error message is missing.", error)
    }
}

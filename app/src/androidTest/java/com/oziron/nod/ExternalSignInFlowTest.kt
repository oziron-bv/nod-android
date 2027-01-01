package com.oziron.nod

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import android.webkit.CookieManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.oziron.nod.security.SecretStores
import com.oziron.nod.web.ExternalSignIn
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

/**
 * External sign-in with a synthetic provider: it opens outside the WebView, carries no key or
 * cookie, and a callback with the right state brings the user back to the original Nod page. A
 * wrong state is refused and cancelling is not an error.
 */
@RunWith(AndroidJUnit4::class)
class ExternalSignInFlowTest {

    private val origin: String
        get() = InstrumentationRegistry.getArguments().getString("nodOrigin").orEmpty()

    private val token: String
        get() = InstrumentationRegistry.getArguments().getString("nodToken").orEmpty()

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @get:Rule(order = 0)
    val cleanStart: ExternalResource = object : ExternalResource() {
        override fun before() {
            Intents.init()
            Intents.intending(hasAction(Intent.ACTION_VIEW))
                .respondWith(ActivityResult(Activity.RESULT_OK, null))
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            SecretStores.wipeSession(context)
            ExternalSignIn.pending = null
            val manager = CookieManager.getInstance()
            manager.removeAllCookies(null)
            manager.flush()
        }

        override fun after() {
            Intents.release()
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule(order = 2)
    val report = ScreenReport()

    @Test
    fun t01_signInOpensOutsideWebViewWithoutKey() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        connect()

        tapSignInLink()
        val pending = waitForPending()
        assertNotNull("The app did not recognise the external sign-in.", pending)
        val p = pending!!
        assertTrue("The launch URL lacks the fresh state.", p.url.contains("state=" + p.state))
        assertFalse("The launch URL must not contain the access key.", p.url.contains(token))
        intended(hasAction(Intent.ACTION_VIEW))
        assertTrue(
            "The WebView went to the provider itself instead of the browser.",
            device.wait(Until.hasObject(By.textContains("NOD-FIXTURE-OK")), 5_000)
        )
    }

    @Test
    fun t02_successReturnsToOriginalPage() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        connect()
        tapSignInLink()
        val pending = waitForPending()
        assertNotNull("No sign-in in progress.", pending)

        callback("nodapp://oauth/callback?code=synthetic&state=${pending!!.state}")

        assertTrue(
            "The original Nod page is not back after signing in.",
            device.wait(Until.hasObject(By.textContains("NOD-FIXTURE-OK")), 60_000)
        )
    }

    @Test
    fun t03_cancellingIsNotAnError() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        connect()
        tapSignInLink()
        val pending = waitForPending()
        assertNotNull("No sign-in in progress.", pending)

        callback("nodapp://oauth/callback?error=access_denied&state=${pending!!.state}")

        assertTrue(
            "The original Nod page is not back after cancelling.",
            device.wait(Until.hasObject(By.textContains("NOD-FIXTURE-OK")), 60_000)
        )
        assertNull(
            "Cancelling must not show a security error.",
            device.wait(Until.findObject(By.textContains("Sign-in failed")), 2_000)
        )
    }

    @Test
    fun t04_wrongStateGivesError() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        connect()
        tapSignInLink()
        val pending = waitForPending()
        assertNotNull("No sign-in in progress.", pending)

        callback("nodapp://oauth/callback?code=synthetic&state=wrong")

        assertTrue(
            "A wrong state gave no clear message.",
            device.wait(Until.hasObject(By.textContains("Sign-in failed")), 60_000)
        )
    }

    private fun connect() {
        compose.onNodeWithContentDescription("Server address").performTextInput(origin)
        compose.onNodeWithContentDescription("Access key").performTextInput(token)
        assertTrue(
            "Nod page is not visible in the WebView.",
            ConnectHelper.tapUntilText(device, "NOD-FIXTURE-OK") {
                compose.onNodeWithContentDescription("Connect").performClick()
            }
        )
    }

    private fun tapSignInLink() {
        val link = device.wait(Until.findObject(By.textContains("sign in")), 30_000)
        assertNotNull("Sign-in link not found on the Nod page.", link)
        link.click()
    }

    private fun waitForPending(): ExternalSignIn.Launch? {
        var attempt = 0
        while (attempt < 100) {
            ExternalSignIn.pending?.let { return it }
            Thread.sleep(100)
            attempt++
        }
        return ExternalSignIn.pending
    }

    private fun callback(url: String) {
        val activity = compose.activity
        activity.runOnUiThread { activity.handleExternalCallback(url) }
    }
}

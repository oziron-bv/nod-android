package com.oziron.nod

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.webkit.CookieManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.content.FileProvider
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.rule.IntentsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.oziron.nod.security.SecretStores
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

/**
 * A file goes through the app's real `onShowFileChooser` to the fixture and arrives byte for
 * byte (SHA-256). Espresso-Intents replaces the system picker with a local test file.
 */
@RunWith(AndroidJUnit4::class)
class UploadContractTest {

    private val origin: String
        get() = InstrumentationRegistry.getArguments().getString("nodOrigin").orEmpty()

    private val token: String
        get() = InstrumentationRegistry.getArguments().getString("nodToken").orEmpty()

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @get:Rule(order = 0)
    val intents = IntentsRule()

    @get:Rule(order = 1)
    val cleanStart: ExternalResource = object : ExternalResource() {
        override fun before() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            SecretStores.wipeSession(context)
            val manager = CookieManager.getInstance()
            manager.removeAllCookies(null)
            manager.flush()
        }
    }

    @get:Rule(order = 2)
    val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule(order = 3)
    val report = ScreenReport()

    @Test
    fun t01_uploadIsByteIdentical() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = File(context.cacheDir, "upload-source.bin")
        val bytes = ByteArray(200_000) { i -> ((i * 17 + 3) and 0xFF).toByte() }
        source.writeBytes(bytes)
        val expected = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        val uri = FileProvider.getUriForFile(context, "com.oziron.nod.testfiles", source)
        val result = Intent().apply {
            data = uri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        intending(hasAction(Intent.ACTION_GET_CONTENT))
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, result))

        compose.onNodeWithContentDescription("Server address").performTextInput(origin)
        compose.onNodeWithContentDescription("Access key").performTextInput(token)
        assertTrue(
            "Nod page is not visible.",
            ConnectHelper.tapUntilText(device, "NOD-FIXTURE-OK") {
                compose.onNodeWithContentDescription("Connect").performClick()
            }
        )

        val uploadLink = device.wait(Until.findObject(By.textContains("upload")), 30_000)
        assertNotNull("Upload link not found.", uploadLink)
        uploadLink.click()
        assertTrue(
            "Upload page is not visible.",
            device.wait(Until.hasObject(By.textContains("FILE-UPLOAD")), 30_000)
        )

        device.click(device.displayWidth / 2, device.displayHeight / 2)

        val resultNode = device.wait(Until.findObject(By.textContains("UPLOAD-OK")), 60_000)
        assertNotNull("No upload confirmation from the fixture.", resultNode)
        assertTrue(
            "Uploaded bytes differ (expected ${expected.take(12)}…).",
            resultNode.text.contains(expected)
        )
        source.delete()
    }
}

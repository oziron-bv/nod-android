package com.oziron.nod

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.webkit.CookieManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.oziron.nod.security.PermissionPolicy
import com.oziron.nod.security.SecretStores
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * End-to-end flows on the emulator against the synthetic fixture: an unreachable server,
 * keyboard and rotation, and the microphone permission.
 *
 * The permission is not revoked inside the test process, because that kills the app.
 * `scripts/emulator-test.sh` does it through adb before the run, which is why the deny test
 * (t03) has to run before the allow test (t04).
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class DeviceFlowTest {

    private val origin: String
        get() = InstrumentationRegistry.getArguments().getString("nodOrigin").orEmpty()

    private val token: String
        get() = InstrumentationRegistry.getArguments().getString("nodToken").orEmpty()

    private val instrumentation
        get() = InstrumentationRegistry.getInstrumentation()

    private val device: UiDevice
        get() = UiDevice.getInstance(instrumentation)

    @get:Rule(order = 0)
    val cleanStart: ExternalResource = object : ExternalResource() {
        override fun before() {
            val context = instrumentation.targetContext
            SecretStores.wipeSession(context)
            val manager = CookieManager.getInstance()
            manager.removeAllCookies(null)
            manager.flush()
            // Rotation is reset inside the rotation test itself, so the next test never starts
            // in the middle of a configuration change.
            runCatching { device.unfreezeRotation() }
        }

        override fun after() {
            runCatching { device.unfreezeRotation() }
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule(order = 2)
    val report = ScreenReport()

    // --- Unreachable server ---

    @Test
    fun t01_unreachableServerGivesClearMessage() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        // A closed port on the emulator loopback.
        val dead = "https://127.0.0.1:59999"
        compose.onNodeWithContentDescription("Server address").performTextInput(dead)
        compose.onNodeWithContentDescription("Access key")
            .performTextInput("synthetic-" + System.nanoTime())

        val message = ConnectHelper.tapUntilText(device, "unreachable") {
            compose.onNodeWithContentDescription("Connect").performClick()
        }
        assertTrue("No clear message for an unreachable server.", message)
        assertNull(
            "A Nod page appeared for an unreachable server.",
            device.findObject(By.textContains("NOD-FIXTURE-OK"))
        )
    }

    // --- Keyboard and rotation ---

    @Test
    fun t02_keyboardAndRotationStayUsable() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        // Focusing the field opens the keyboard.
        compose.onNodeWithContentDescription("Server address").performClick()
        compose.onNodeWithContentDescription("Server address").performTextInput(origin)
        compose.waitForIdle()

        // The key field and the button must be reachable with the keyboard open.
        compose.onNodeWithContentDescription("Access key")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Connect")
            .performScrollTo().assertIsDisplayed()

        // Rotate to landscape and wait until the new orientation is active.
        rotateTo(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, landscape = true)

        compose.onNodeWithContentDescription("Server address")
            .performScrollTo().assertExists()
        // Type again after rotating and use the button: it has to work.
        val address = compose.onNodeWithContentDescription("Server address")
        address.performTextClearance()
        address.performTextInput(origin)
        val key = compose.onNodeWithContentDescription("Access key")
        key.performScrollTo()
        key.performTextClearance()
        key.performTextInput(token)

        val outcome = ConnectHelper.tapUntilText(device, "NOD-FIXTURE-OK") {
            compose.onNodeWithContentDescription("Connect")
                .performScrollTo().performClick()
        }
        assertTrue("Connecting did not work after rotating.", outcome)

        // Back to portrait, so the next test starts from a stable state.
        rotateTo(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, landscape = false)
    }

    // --- Microphone: allow and deny ---

    @Test
    fun t03_denyingMicrophoneGivesNoAudio() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        connect()
        openAudioAndStart()

        assertTrue(
            "The app did not ask for the microphone.",
            answerPermission(allow = false)
        )

        val outcome = device.wait(Until.hasObject(By.textStartsWith("AUDIO-ERROR")), 30_000)
        assertNotNull("The page did not report a refusal.", outcome)
        assertNull(
            "Audio came through without permission.",
            device.findObject(By.textStartsWith("AUDIO-OK"))
        )
        assertTrue(
            "Microphone permission is still on after denying.",
            ContextCompat.checkSelfPermission(
                instrumentation.targetContext,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        )
    }

    @Test
    fun t04_allowingMicrophoneGivesAccess() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        connect()
        openAudioAndStart()

        assertTrue(
            "The app did not ask for the microphone.",
            answerPermission(allow = true)
        )
        assertTrue(
            "Microphone permission was not granted after allowing.",
            waitUntilMicrophoneGranted()
        )

        // Once allowed, the page must not see a refusal. A missing audio device on the emulator
        // is a limit of the device, not a refusal.
        val outcome = device.wait(Until.hasObject(By.text("AUDIO-OK")), 30_000) ||
            device.wait(Until.hasObject(By.textStartsWith("AUDIO-ERROR")), 5_000)
        assertTrue("The audio result never came.", outcome)
        val error = device.findObject(By.textStartsWith("AUDIO-ERROR"))
        if (error != null) {
            val text = error.text
            assertFalse(
                "The app refused audio despite the permission: $text",
                text.contains("NotAllowed") || text.contains("PermissionDenied")
            )
        }
    }

    @Test
    fun t05_cameraIsNeverGranted() {
        // Deterministic, without a dialog: only audio, and only for the exact server origin.
        val requested = setOf(PermissionPolicy.AUDIO, PermissionPolicy.VIDEO)
        val given = PermissionPolicy.grantedResources(origin, origin, requested)
        assertTrue(
            "Camera must never be granted, not even together with audio.",
            given == setOf(PermissionPolicy.AUDIO)
        )
        assertTrue(
            "Audio must not go to another origin.",
            PermissionPolicy.grantedResources("https://evil.example", origin, requested).isEmpty()
        )
    }

    // --- Helpers ---

    private fun connect() {
        compose.onNodeWithContentDescription("Server address").performScrollTo().performTextInput(origin)
        compose.onNodeWithContentDescription("Access key").performScrollTo().performTextInput(token)
        assertTrue(
            "Nod page is not visible in the WebView.",
            ConnectHelper.tapUntilText(device, "NOD-FIXTURE-OK") {
                compose.onNodeWithContentDescription("Connect").performScrollTo().performClick()
            }
        )
    }

    private fun openAudioAndStart() {
        val link = device.wait(Until.findObject(By.text("open audio test")), 30_000)
        assertNotNull("Audio link not found on the Nod page.", link)
        link.click()
        val start = device.wait(Until.findObject(By.text("start audio")), 30_000)
        assertNotNull("Start button of the audio test not found.", start)
        start.click()
    }

    /** Rotates this activity only and waits until the display has followed. */
    private fun rotateTo(orientation: Int, landscape: Boolean, timeoutMs: Long = 20_000) {
        runCatching { compose.activity.requestedOrientation = orientation }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(200)
            val rotation = runCatching { device.displayRotation }.getOrDefault(0)
            val ready = if (landscape) rotation != 0 else rotation == 0
            if (ready) break
        }
        // Give the activity time to finish the configuration change.
        Thread.sleep(1_500)
        runCatching { compose.waitForIdle() }
    }

    /**
     * Answers the system permission dialog. Looks for the button by resource id and by text,
     * and checks that the choice really came through: the dialog is not always clickable while
     * it animates.
     */
    private fun answerPermission(allow: Boolean, timeoutMs: Long = 30_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        var tapped = false
        while (System.currentTimeMillis() < deadline) {
            if (allow && microphoneGranted()) return true
            val button = findPermissionButton(allow)
            if (button == null) {
                if (allow && microphoneGranted()) return true
                if (tapped && !dialogOpen()) return !allow
                Thread.sleep(300)
                continue
            }
            device.waitForIdle(500)
            tapped = true
            runCatching { button.click() }
            Thread.sleep(800)
        }
        return allow && microphoneGranted()
    }

    private fun findPermissionButton(allow: Boolean): UiObject2? {
        val packages = listOf(
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller"
        )
        val ids = if (allow) {
            listOf(
                "permission_allow_foreground_only_button",
                "permission_allow_one_time_button",
                "permission_allow_button"
            )
        } else {
            listOf("permission_deny_button")
        }
        for (pkg in packages) {
            for (id in ids) {
                device.findObject(By.res(pkg, id))?.let { return it }
            }
        }
        val texts = if (allow) {
            listOf("While using the app", "Only this time", "Allow")
        } else {
            listOf("Don’t allow", "Don't allow", "Deny")
        }
        for (text in texts) {
            device.findObject(By.text(text))?.let { return it }
        }
        return null
    }

    private fun dialogOpen(): Boolean =
        findPermissionButton(true) != null || findPermissionButton(false) != null

    private fun microphoneGranted(): Boolean =
        ContextCompat.checkSelfPermission(
            instrumentation.targetContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    private fun waitUntilMicrophoneGranted(timeoutMs: Long = 10_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (microphoneGranted()) return true
            Thread.sleep(100)
        }
        return false
    }
}

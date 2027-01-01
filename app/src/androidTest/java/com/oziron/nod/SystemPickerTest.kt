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
import java.security.MessageDigest
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

/**
 * Uses the real system file picker, which puts the app in the background. The page has to
 * survive that: otherwise an upload has nowhere to go and a download never starts.
 */
@RunWith(AndroidJUnit4::class)
class SystemPickerTest {

    private val origin: String
        get() = InstrumentationRegistry.getArguments().getString("nodOrigin").orEmpty()

    private val token: String
        get() = InstrumentationRegistry.getArguments().getString("nodToken").orEmpty()

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private val picker = By.pkg(Pattern.compile("com\\.(google\\.)?android\\.documentsui"))

    @get:Rule(order = 0)
    val cleanStart: ExternalResource = object : ExternalResource() {
        override fun before() {
            SecretStores.wipeSession(InstrumentationRegistry.getInstrumentation().targetContext)
            CookieManager.getInstance().flush()
            device.executeShellCommand("rm -f $SAVED_FILE")
        }

        override fun after() {
            device.executeShellCommand("rm -f $SAVED_FILE")
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule(order = 2)
    val report = ScreenReport()

    @Test
    fun t01_pageSurvivesFilePicker() {
        connect()
        open("upload")
        val before = Screen.find(device, By.textContains("LOAD-"), TIMEOUT_MS)?.text
        assertNotNull("Upload page is not visible.", before)

        device.click(device.displayWidth / 2, device.displayHeight / 2)
        assertTrue("The file picker did not open.", Screen.has(device, picker, TIMEOUT_MS))
        Thread.sleep(2_000)
        var presses = 0
        while (device.hasObject(picker) && presses < 4) {
            device.pressBack()
            device.wait(Until.gone(picker), 5_000)
            presses++
        }

        val after = Screen.find(device, By.textContains("LOAD-"), TIMEOUT_MS)?.text
        assertEquals("The page was reloaded behind the file picker.", before, after)
    }

    @Test
    fun t02_downloadIsSavedThroughPicker() {
        connect()
        open("download")
        val save = Screen.find(
            device,
            By.text(Pattern.compile("save", Pattern.CASE_INSENSITIVE)).enabled(true),
            TIMEOUT_MS
        )
        assertNotNull("The save screen did not open.", save)
        save!!.click()

        val content = sha256("nod-fixture-download".toByteArray())
        val expected = sha256(content).joinToString("") { "%02x".format(it) }
        var found = ""
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        while (System.currentTimeMillis() < deadline && !found.startsWith(expected)) {
            Thread.sleep(500)
            found = device.executeShellCommand("sha256sum $SAVED_FILE")
        }
        assertTrue("The downloaded file is missing or different: $found", found.startsWith(expected))
    }

    private fun open(linkText: String) {
        val link = Screen.find(device, By.text(linkText), TIMEOUT_MS)
        assertNotNull("Link '$linkText' not found.", link)
        link!!.click()
    }

    private fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    private fun connect() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        compose.onNodeWithContentDescription("Server address").performTextInput(origin)
        compose.onNodeWithContentDescription("Access key").performTextInput(token)
        assertTrue(
            "Nod page is not visible.",
            ConnectHelper.tapUntilText(device, "NOD-FIXTURE-OK") {
                compose.onNodeWithContentDescription("Connect").performClick()
            }
        )
    }

    private companion object {
        const val TIMEOUT_MS = 60_000L
        const val SAVED_FILE = "/sdcard/Download/fixture.bin"
    }
}

package com.oziron.nod

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.oziron.nod.security.SecretStores
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

/** The address field, the key field and the connect button have accessible labels. */
@RunWith(AndroidJUnit4::class)
class SetupUiContractTest {

    @get:Rule(order = 0)
    val cleanStart: ExternalResource = object : ExternalResource() {
        override fun before() {
            SecretStores.wipeSession(InstrumentationRegistry.getInstrumentation().targetContext)
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun t01_fieldsAndButtonAreLabelled() {
        compose.onNodeWithContentDescription("Server address").assertExists()
        compose.onNodeWithContentDescription("Access key").assertExists()
        compose.onNodeWithContentDescription("Connect").assertExists()
    }
}

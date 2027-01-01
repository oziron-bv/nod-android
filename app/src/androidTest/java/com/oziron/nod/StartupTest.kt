package com.oziron.nod

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** The app starts and builds its window. */
@RunWith(AndroidJUnit4::class)
class StartupTest {

    @Test
    fun t01_startBuildsWindow() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull("No window after start.", activity.window.decorView)
            }
        }
    }
}

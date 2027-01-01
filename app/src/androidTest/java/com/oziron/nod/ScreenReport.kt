package com.oziron.nod

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.ByteArrayOutputStream
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** Logs the texts on screen when a test fails; an emulator in CI is otherwise hard to follow. */
class ScreenReport : TestWatcher() {
    override fun failed(e: Throwable, description: Description) {
        val dump = ByteArrayOutputStream()
        runCatching {
            UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
                .dumpWindowHierarchy(dump)
        }
        val texts = Regex(""" (?:text|content-desc)="([^"]+)"""").findAll(dump.toString("UTF-8"))
            .map { it.groupValues[1] }
            .joinToString(" | ")
        val page = runCatching { Page.visibleText() }.getOrNull()?.replace('\n', '/')
        Log.i("ScreenReport", "com.oziron.nod ${description.displayName}: $texts [page: $page]")
    }
}

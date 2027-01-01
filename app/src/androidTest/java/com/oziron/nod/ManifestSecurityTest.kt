package com.oziron.nod

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks on the installed package: minimal permissions, no backup, and only the launcher
 * activity exported.
 */
@RunWith(AndroidJUnit4::class)
class ManifestSecurityTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun requestedPermissions(): Set<String> {
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        return info.requestedPermissions?.toSet() ?: emptySet()
    }

    @Test
    fun t01_packageName() {
        assertEquals("com.oziron.nod", context.packageName)
    }

    @Test
    fun t02_backupIsOff() {
        val flags = context.applicationInfo.flags
        assertTrue(
            "Android backup must be off.",
            (flags and ApplicationInfo.FLAG_ALLOW_BACKUP) == 0
        )
    }

    @Test
    fun t03_minimalPermissions() {
        val permissions = requestedPermissions()
        assertTrue("INTERNET is missing.", permissions.contains(Manifest.permission.INTERNET))
        assertTrue("RECORD_AUDIO is missing.", permissions.contains(Manifest.permission.RECORD_AUDIO))
        listOf(
            Manifest.permission.CAMERA,
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
            "android.permission.MANAGE_EXTERNAL_STORAGE",
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.READ_CONTACTS
        ).forEach { permission ->
            assertFalse("Unneeded permission: $permission", permissions.contains(permission))
        }
    }

    @Test
    fun t04_onlyLauncherIsExported() {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        assertNotNull("No launcher activity found.", launch)
        val launcherClass = launch!!.component?.className
        val activities = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_ACTIVITIES
        ).activities ?: emptyArray()
        activities.filter { it.exported }.forEach { activity ->
            assertEquals(
                "Only the launcher activity may be exported: ${activity.name}",
                launcherClass,
                activity.name
            )
        }
    }
}

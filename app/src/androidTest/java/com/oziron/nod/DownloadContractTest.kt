package com.oziron.nod

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.oziron.nod.connection.NodAccess
import com.oziron.nod.files.Downloader
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/** An ordinary download writes the server's bytes unchanged, and a 401 writes nothing. */
@RunWith(AndroidJUnit4::class)
class DownloadContractTest {

    private val origin: String
        get() = InstrumentationRegistry.getArguments().getString("nodOrigin").orEmpty()

    private val token: String
        get() = InstrumentationRegistry.getArguments().getString("nodToken").orEmpty()

    private fun sessionCookie(): String {
        val access = NodAccess.authenticate(origin, token)
        assertNull("Sign-in failed: ${access.error}", access.error)
        return access.cookie?.substringBefore(';') ?: ""
    }

    @Test
    fun t01_downloadIsByteIdentical() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        val cookie = sessionCookie()
        assertTrue("No session cookie received.", cookie.isNotEmpty())

        val expected = MessageDigest.getInstance("SHA-256")
            .digest("nod-fixture-download".toByteArray(Charsets.UTF_8))

        val out = ByteArrayOutputStream()
        val ok = Downloader.fetch("$origin/api/download", cookie, out)
        assertTrue("Download did not report success.", ok)
        assertArrayEquals("Downloaded bytes differ from the source.", expected, out.toByteArray())
    }

    @Test
    fun t02_errorWritesNoPartialFile() {
        assumeTrue("Fixture arguments are missing.", origin.isNotBlank() && token.isNotBlank())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val temp = File.createTempFile("nod-download-", ".part", context.cacheDir)
        try {
            FileOutputStream(temp).use { output ->
                val ok = Downloader.fetch(
                    "$origin/api/download",
                    "nod_session=invalid-" + System.nanoTime(),
                    output
                )
                assertFalse("Download with an invalid session reported success.", ok)
            }
            assertTrue("Data was written on a 401.", temp.length() == 0L)
        } finally {
            temp.delete()
        }
    }
}

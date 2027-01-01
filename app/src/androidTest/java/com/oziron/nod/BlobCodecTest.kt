package com.oziron.nod

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oziron.nod.files.BlobCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

/** The base64 chunks that come out of the WebView are turned back into exactly the same bytes. */
@RunWith(AndroidJUnit4::class)
class BlobCodecTest {

    @Test
    fun t01_chunksAreByteIdentical() {
        val data = ByteArray(1_300_000) { i -> ((i * 31 + 7) and 0xFF).toByte() }
        val step = 524_288
        val out = ByteArrayOutputStream()
        var offset = 0
        while (offset < data.size) {
            val end = minOf(offset + step, data.size)
            val part = data.copyOfRange(offset, end)
            val base64 = Base64.encodeToString(part, Base64.NO_WRAP)
            out.write(BlobCodec.decodeChunk(base64))
            offset = end
        }
        assertArrayEquals("Blob chunks are not byte-identical.", data, out.toByteArray())
    }
}

package com.oziron.nod.files

import android.util.Base64

/** Decodes the base64 chunks that [BlobExporter] reads from the page. */
object BlobCodec {
    fun decodeChunk(base64: String): ByteArray = Base64.decode(base64, Base64.DEFAULT)
}

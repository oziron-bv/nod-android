package com.oziron.nod.connection

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.assertEquals
import org.junit.Test

/** Offline, TLS and refused-key errors are told apart. */
class ErrorClassifierTest {

    @Test
    fun t01_refusedKey() {
        assertEquals(ConnectionError.UNAUTHORIZED, ErrorClassifier.classify(401, null))
        assertEquals(ConnectionError.UNAUTHORIZED, ErrorClassifier.classify(403, null))
    }

    @Test
    fun t02_serverError() {
        assertEquals(ConnectionError.SERVER_REJECTED, ErrorClassifier.classify(500, null))
        assertEquals(ConnectionError.SERVER_REJECTED, ErrorClassifier.classify(404, null))
    }

    @Test
    fun t03_tlsError() {
        assertEquals(
            ConnectionError.TLS,
            ErrorClassifier.classify(null, SSLHandshakeException("certificate"))
        )
        assertEquals(
            ConnectionError.TLS,
            ErrorClassifier.classify(null, CertificateException("certificate"))
        )
    }

    @Test
    fun t04_offline() {
        assertEquals(ConnectionError.OFFLINE, ErrorClassifier.classify(null, UnknownHostException()))
        assertEquals(ConnectionError.OFFLINE, ErrorClassifier.classify(null, ConnectException()))
        assertEquals(ConnectionError.OFFLINE, ErrorClassifier.classify(null, SocketTimeoutException()))
    }

    @Test
    fun t05_unknown() {
        assertEquals(ConnectionError.UNKNOWN, ErrorClassifier.classify(null, null))
        assertEquals(ConnectionError.UNKNOWN, ErrorClassifier.classify(null, IllegalStateException()))
    }
}

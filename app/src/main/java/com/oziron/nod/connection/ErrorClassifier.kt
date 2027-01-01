package com.oziron.nod.connection

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException

enum class ConnectionError {
    OFFLINE,
    TLS,
    UNAUTHORIZED,
    SERVER_REJECTED,
    UNKNOWN
}

/**
 * Turns an HTTP status or exception into a child of error the user can recognise, without
 * leaking secrets.
 */
object ErrorClassifier {
    fun classify(httpStatus: Int?, cause: Throwable?): ConnectionError {
        val chain = causeChain(cause).toList()
        if (chain.any { it is SSLException || it is CertificateException }) {
            return ConnectionError.TLS
        }
        if (chain.any { it is UnknownHostException || it is ConnectException || it is NoRouteToHostException || it is SocketTimeoutException || it is java.io.InterruptedIOException }) {
            return ConnectionError.OFFLINE
        }
        if (httpStatus != null) {
            return when (httpStatus) {
                401, 403 -> ConnectionError.UNAUTHORIZED
                else -> ConnectionError.SERVER_REJECTED
            }
        }
        return ConnectionError.UNKNOWN
    }

    private fun causeChain(cause: Throwable?): Sequence<Throwable> = sequence {
        var current = cause
        var depth = 0
        while (current != null && depth < 10) {
            yield(current)
            current = current.cause
            depth++
        }
    }
}

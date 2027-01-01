package com.oziron.nod.files

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.WebView
import java.io.OutputStream

/**
 * Writes a `blob:` URL from a WebView to [output], byte for byte.
 *
 * A WebView cannot save a blob by itself, and an interface added with `addJavascriptInterface`
 * only becomes visible after the next page load. So the page reads the blob into memory
 * (`fetch`, with an XHR fallback) and the app pulls it out in base64 chunks of 64 KiB through
 * `evaluateJavascript`. That works on a page that is already loaded and keeps memory bounded.
 *
 * [onComplete] is called once: `true` when everything was written and closed, `false` on an
 * error or time-out. On `false` the caller removes the target, so no partial file is left
 * behind.
 */
object BlobExporter {
    private const val CHUNK = 64 * 1024
    private const val POLL_MS = 100L
    private const val LOAD_TIMEOUT_MS = 10_000L
    private const val TOTAL_TIMEOUT_MS = 110_000L

    fun export(
        webView: WebView,
        blobUrl: String,
        output: OutputStream,
        onComplete: (Boolean) -> Unit
    ) {
        val url = unescape(blobUrl)
        val handler = Handler(Looper.getMainLooper())
        val state = State(webView, output, handler, onComplete)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            state.begin(url)
        } else {
            handler.post { state.begin(url) }
        }
    }

    /** The blob URL may arrive JSON-escaped (`\/` instead of `/`) or quoted. */
    private fun unescape(raw: String): String =
        raw.trim().trim('"').replace("\\/", "/")

    private fun unquote(raw: String?): String {
        if (raw == null) return ""
        var s = raw.trim()
        if (s == "null") return ""
        if (s.length >= 2 && s.startsWith('"') && s.endsWith('"')) {
            s = s.substring(1, s.length - 1)
        }
        return s.replace("\\/", "/").replace("\\\"", "\"")
    }

    private class State(
        private val webView: WebView,
        private val output: OutputStream,
        private val handler: Handler,
        private val onComplete: (Boolean) -> Unit
    ) {
        private var finished = false
        private var startedAt = 0L

        fun begin(url: String) {
            startedAt = SystemClock.elapsedRealtime()
            webView.evaluateJavascript(initScript(url)) { pollReady() }
        }

        private fun pollReady() {
            if (finished) return
            if (SystemClock.elapsedRealtime() - startedAt > LOAD_TIMEOUT_MS) {
                fail()
                return
            }
            webView.evaluateJavascript("window.__nodBlobState || 'none'") { result ->
                when (val s = unquote(result)) {
                    "ready" -> pull()
                    "error" -> fail()
                    "done" -> finishOk()
                    else -> handler.postDelayed({ pollReady() }, POLL_MS)
                }
            }
        }

        private fun pull() {
            if (finished) return
            if (SystemClock.elapsedRealtime() - startedAt > TOTAL_TIMEOUT_MS) {
                fail()
                return
            }
            webView.evaluateJavascript(nextScript(CHUNK)) { result ->
                val s = unquote(result)
                when {
                    s == "DONE" -> finishOk()
                    s.isEmpty() || s == "ERR" -> fail()
                    else -> {
                        val ok = runCatching { output.write(BlobCodec.decodeChunk(s)) }.isSuccess
                        if (ok) {
                            handler.post { pull() }
                        } else {
                            fail()
                        }
                    }
                }
            }
        }

        private fun finishOk() {
            if (finished) return
            finished = true
            val flushOk = runCatching { output.flush() }.isSuccess
            val closeOk = runCatching { output.close() }.isSuccess
            onComplete(flushOk && closeOk)
        }

        private fun fail() {
            if (finished) return
            finished = true
            runCatching { output.close() }
            onComplete(false)
        }
    }

    private fun initScript(blobUrl: String): String {
        val url = jsString(blobUrl)
        return """
            (function() {
              window.__nodBlob = null;
              window.__nodBlobPos = 0;
              window.__nodBlobState = 'loading';
              function done(buffer) {
                if (window.__nodBlobState !== 'loading') return;
                if (!buffer) { window.__nodBlobState = 'error'; return; }
                window.__nodBlob = new Uint8Array(buffer);
                window.__nodBlobPos = 0;
                window.__nodBlobState = 'ready';
              }
              try {
                fetch($url).then(function(resp) {
                  if (!resp.ok) throw new Error('status ' + resp.status);
                  return resp.arrayBuffer();
                }).then(done).catch(function() {
                  if (window.__nodBlobState === 'loading') window.__nodBlobState = 'error';
                });
              } catch (e) {}
              setTimeout(function() {
                if (window.__nodBlobState !== 'loading') return;
                try {
                  var xhr = new XMLHttpRequest();
                  xhr.open('GET', $url, true);
                  xhr.responseType = 'arraybuffer';
                  xhr.onload = function() { done(xhr.response); };
                  xhr.onerror = function() {
                    if (window.__nodBlobState === 'loading') window.__nodBlobState = 'error';
                  };
                  xhr.send();
                } catch (e) {
                  if (window.__nodBlobState === 'loading') window.__nodBlobState = 'error';
                }
              }, 5000);
              return window.__nodBlobState;
            })();
        """.trimIndent()
    }

    private fun nextScript(step: Int): String {
        return """
            (function() {
              var s = window.__nodBlob;
              if (!s) return 'ERR';
              var p = window.__nodBlobPos || 0;
              if (p >= s.length) { window.__nodBlobState = 'done'; return 'DONE'; }
              var e = Math.min(p + $step, s.length);
              window.__nodBlobPos = e;
              var text = '';
              var block = 32768;
              for (var i = p; i < e; i += block) {
                text += String.fromCharCode.apply(
                  null, s.subarray(i, Math.min(i + block, e))
                );
              }
              return btoa(text);
            })();
        """.trimIndent()
    }

    private fun jsString(value: String): String = buildString {
        append('"')
        for (c in value) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '<' -> append("\\u003c")
                '>' -> append("\\u003e")
                else -> append(c)
            }
        }
        append('"')
    }
}

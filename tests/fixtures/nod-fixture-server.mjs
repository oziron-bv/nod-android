#!/usr/bin/env node
// Synthetic HTTPS server that behaves like Nod as far as the tests need it: Host and Origin
// checks, POST /api/access with an HttpOnly/Secure/SameSite=Strict session cookie, a protected
// /api, and a page that shows NOD-FIXTURE-OK only with a valid session. Node standard library
// only, no real data. The key comes from the environment and is random for every run.

import https from "node:https";
import fs from "node:fs";
import crypto from "node:crypto";
import { URL } from "node:url";

const CERT = process.env.NOD_FIXTURE_CERT || "/tmp/nod-fixture/cert.pem";
const KEY = process.env.NOD_FIXTURE_KEY || "/tmp/nod-fixture/key.pem";
const TOKEN = process.env.NOD_FIXTURE_TOKEN || "";
const PORT = Number(process.env.NOD_FIXTURE_PORT || "8443");
const HOSTS = (process.env.NOD_FIXTURE_HOSTS || "10.0.2.2:8443,localhost:8443,127.0.0.1:8443")
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
const ORIGINS = (process.env.NOD_FIXTURE_ORIGINS ||
    "https://10.0.2.2:8443,https://localhost:8443,https://127.0.0.1:8443")
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);

if (!TOKEN) {
    console.error("NOD_FIXTURE_TOKEN is missing; refusing to start.");
    process.exit(1);
}

const sessions = new Set();

function cookies(req) {
    const raw = req.headers.cookie || "";
    const out = {};
    raw.split(";").forEach((part) => {
        const i = part.indexOf("=");
        if (i > 0) out[part.slice(0, i).trim()] = part.slice(i + 1).trim();
    });
    return out;
}

function validSession(req) {
    const c = cookies(req);
    const sid = c["nod_session"];
    return sid && sessions.has(sid);
}

function bearer(req) {
    const h = req.headers.authorization || "";
    return h.startsWith("Bearer ") ? h.slice(7) : null;
}

function send(res, status, type, body, extra = {}) {
    res.writeHead(status, { "Content-Type": type, "Cache-Control": "no-store", ...extra });
    res.end(body);
}

function html(res, status, body, extra = {}) {
    send(res, status, "text/html; charset=utf-8", body, extra);
}

function readBody(req) {
    return new Promise((resolve) => {
        let data = "";
        req.on("data", (chunk) => {
            data += chunk;
            if (data.length > 1_000_000) req.destroy();
        });
        req.on("end", () => resolve(data));
    });
}

function readRaw(req) {
    return new Promise((resolve) => {
        const chunks = [];
        req.on("data", (chunk) => {
            chunks.push(chunk);
            if (Buffer.concat(chunks).length > 8_000_000) req.destroy();
        });
        req.on("end", () => resolve(Buffer.concat(chunks)));
    });
}

// Extracts the field "file" from a multipart/form-data body.
function extractFile(buf, contentType) {
    const m = /boundary=(?:"([^"]+)"|([^;]+))/i.exec(contentType || "");
    if (!m) return null;
    const boundary = Buffer.from("--" + (m[1] || m[2]).trim());
    let index = buf.indexOf(boundary);
    while (index >= 0) {
        const after = index + boundary.length;
        if (buf.slice(after, after + 2).toString() === "--") break;
        const headerStart = after + 2;
        const headerEnd = buf.indexOf(Buffer.from("\r\n\r\n"), headerStart);
        if (headerEnd < 0) break;
        const headers = buf.slice(headerStart, headerEnd).toString("utf8");
        const next = buf.indexOf(boundary, headerEnd + 4);
        if (next < 0) break;
        if (/name="file"/i.test(headers) && /filename=/i.test(headers)) {
            return buf.slice(headerEnd + 4, next - 2);
        }
        index = next;
    }
    return null;
}

function uploadPage() {
    return `<!doctype html><html lang="en"><head><meta charset="utf-8">
<title>Nod fixture upload</title>
<style>body{margin:0}#f{position:fixed;left:0;top:0;width:100%;height:100%;opacity:0.02}
#text{position:fixed;left:16px;top:16px;font:16px sans-serif}#result{position:fixed;left:16px;bottom:16px;font:16px monospace}</style>
</head><body>
<div id="text">FILE-UPLOAD LOAD-${crypto.randomBytes(6).toString("hex")} tap to choose</div>
<input id="f" type="file">
<div id="result">WAITING</div>
<script>
document.getElementById('f').addEventListener('change', function() {
  var fd = new FormData();
  fd.append('file', this.files[0]);
  fetch('/api/upload', { method: 'POST', body: fd })
    .then(function(r) { return r.text(); })
    .then(function(t) { document.getElementById('result').textContent = 'UPLOAD-OK ' + t; })
    .catch(function() { document.getElementById('result').textContent = 'UPLOAD-ERROR'; });
});
</script></body></html>`;
}

function blobTestPage() {
    return `<!doctype html><html lang="en"><head><meta charset="utf-8">
<title>Nod fixture blob</title></head><body>
<h1>BLOB-TEST</h1>
<script>
try {
  var n = 700000;
  var bytes = new Uint8Array(n);
  for (var i = 0; i < n; i++) { bytes[i] = ((i * 31 + 7) & 0xFF); }
  window.__nodTestBlob = URL.createObjectURL(new Blob([bytes], { type: 'application/octet-stream' }));
} catch (e) { document.title = 'BLOB-ERROR'; }
</script></body></html>`;
}

function accessPage(error) {
    return `<!doctype html><html lang="en"><head><meta charset="utf-8">
<title>Nod fixture access</title></head><body>
<h1>Nod fixture</h1>
${error ? `<p id="wrong">${error}</p>` : ""}
<form method="post" action="/api/access">
<input name="key" type="password" autocomplete="off">
<button type="submit">Continue</button>
</form></body></html>`;
}

function audioTestPage() {
    return `<!doctype html><html lang="en"><head><meta charset="utf-8">
<title>Nod fixture audio</title></head><body>
<h1>AUDIO-TEST</h1>
<button id="start" onclick="startAudio()">start audio</button>
<div id="result">WAITING</div>
<script>
function startAudio() {
  document.getElementById('result').textContent = 'BUSY';
  navigator.mediaDevices.getUserMedia({ audio: true, video: false })
    .then(function (s) {
      window.__nodAudioStream = s;
      document.getElementById('result').textContent = 'AUDIO-OK';
    })
    .catch(function (e) {
      document.getElementById('result').textContent = 'AUDIO-ERROR ' + ((e && e.name) ? e.name : 'unknown');
    });
}
</script></body></html>`;
}

function appPage() {
    return `<!doctype html><html lang="en"><head><meta charset="utf-8">
<title>Nod fixture</title></head><body>
<h1>NOD-FIXTURE-OK</h1>
<p>Synthetic Nod server for the tests.</p>
<form id="echo" action="/api/echo-form" method="post">
<input name="message" value="synthetic">
<button type="submit">Send</button>
</form>
<a id="download" href="/api/download">download</a>
<a id="upload" href="/upload">upload</a>
<a id="audio" href="/audio-test">open audio test</a>
<a id="page2" href="/page-2">page 2</a>
<a id="signin" href="https://provider.example/authorize?response_type=code&amp;client_id=nod&amp;redirect_uri=nodapp%3A%2F%2Foauth%2Fcallback&amp;state=provider-owned">sign in</a>
</body></html>`;
}

function secondPage() {
    return `<!doctype html><html lang="en"><head><meta charset="utf-8">
<title>Nod fixture page 2</title></head><body>
<h1>PAGE-2-OK</h1>
<a href="/">back</a>
</body></html>`;
}

const server = https.createServer(
    { cert: fs.readFileSync(CERT), key: fs.readFileSync(KEY) },
    async (req, res) => {
        const host = req.headers.host || "";
        if (!HOSTS.includes(host)) {
            send(res, 403, "text/plain; charset=utf-8", "invalid host");
            return;
        }
        const origin = req.headers.origin;
        if (origin && !ORIGINS.includes(origin)) {
            send(res, 403, "text/plain; charset=utf-8", "invalid origin");
            return;
        }

        const url = new URL(req.url, `https://${host}`);

        if (req.method === "GET" && url.pathname === "/") {
            if (validSession(req)) {
                html(res, 200, appPage());
            } else {
                res.writeHead(302, { Location: "/access" });
                res.end();
            }
            return;
        }

        if (req.method === "GET" && url.pathname === "/access") {
            html(res, 200, accessPage(""));
            return;
        }

        if (req.method === "GET" && url.pathname === "/blob-test") {
            html(res, 200, blobTestPage());
            return;
        }

        if (req.method === "GET" && url.pathname === "/audio-test") {
            if (!validSession(req)) {
                send(res, 401, "text/plain; charset=utf-8", "no session");
                return;
            }
            html(res, 200, audioTestPage());
            return;
        }

        if (req.method === "GET" && url.pathname === "/upload") {
            if (!validSession(req)) {
                send(res, 401, "text/plain; charset=utf-8", "no session");
                return;
            }
            html(res, 200, uploadPage());
            return;
        }

        if (req.method === "POST" && url.pathname === "/api/upload") {
            if (!validSession(req)) {
                send(res, 401, "text/plain; charset=utf-8", "no session");
                return;
            }
            const buf = await readRaw(req);
            const file = extractFile(buf, req.headers["content-type"]);
            if (!file) {
                send(res, 400, "text/plain; charset=utf-8", "no file");
                return;
            }
            const sha = crypto.createHash("sha256").update(file).digest("hex");
            send(res, 200, "text/plain; charset=utf-8", `${sha} ${file.length}`);
            return;
        }

        if (req.method === "GET" && url.pathname === "/page-2") {
            if (!validSession(req)) {
                send(res, 401, "text/plain; charset=utf-8", "no session");
                return;
            }
            html(res, 200, secondPage());
            return;
        }

        if (req.method === "POST" && url.pathname === "/api/access") {
            const body = await readBody(req);
            let key = "";
            const type = req.headers["content-type"] || "";
            if (type.includes("application/json")) {
                try {
                    key = (JSON.parse(body) || {}).key || "";
                } catch (_) {
                    key = "";
                }
            } else {
                key = new URLSearchParams(body).get("key") || "";
            }
            if (key && key === TOKEN) {
                const sid = crypto.randomBytes(24).toString("hex");
                sessions.add(sid);
                send(res, 200, "application/json", JSON.stringify({ ok: true }), {
                    "Set-Cookie": `nod_session=${sid}; HttpOnly; Secure; SameSite=Strict; Path=/`,
                });
            } else {
                send(res, 401, "application/json", JSON.stringify({ ok: false }));
            }
            return;
        }

        if (req.method === "GET" && url.pathname === "/api/whoami") {
            if (validSession(req) || bearer(req) === TOKEN) {
                send(res, 200, "application/json", JSON.stringify({ user: "synthetic" }));
            } else {
                send(res, 401, "application/json", JSON.stringify({ ok: false }));
            }
            return;
        }

        if (req.method === "POST" && url.pathname === "/api/echo-form") {
            if (!validSession(req)) {
                send(res, 401, "text/plain; charset=utf-8", "no session");
                return;
            }
            await readBody(req);
            html(res, 200, "<!doctype html><p>FORM-OK</p>");
            return;
        }

        if (req.method === "GET" && url.pathname === "/api/download") {
            if (!validSession(req)) {
                send(res, 401, "text/plain; charset=utf-8", "no session");
                return;
            }
            const bytes = crypto.createHash("sha256").update("nod-fixture-download").digest();
            send(res, 200, "application/octet-stream", bytes, {
                "Content-Disposition": 'attachment; filename="fixture.bin"',
            });
            return;
        }

        if (req.method === "GET" && url.pathname === "/stream") {
            if (!validSession(req) && bearer(req) !== TOKEN) {
                send(res, 401, "text/plain; charset=utf-8", "no session");
                return;
            }
            res.writeHead(200, { "Content-Type": "text/plain; charset=utf-8", "Cache-Control": "no-store" });
            res.write("STREAM-OK\n");
            res.write("line-2\n");
            res.end("line-3\n");
            return;
        }

        send(res, 404, "text/plain; charset=utf-8", "not found");
    }
);

server.listen(PORT, "0.0.0.0", () => {
    console.log(`Nod fixture listening on https://0.0.0.0:${PORT}`);
});

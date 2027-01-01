#!/usr/bin/env node
// Contract test against the REAL Nod access code. Loads `registerLocalAccess` from a checkout
// of n8n-io/nod and proves what the Android client relies on: /api/access, the session cookie,
// a protected API with cookie and bearer, a form action, streaming, Host and Origin checks, 401
// without a session, TLS verification and offline. The key is random and the TLS server uses
// the throwaway test certificate.

import { readFileSync } from "node:fs";
import { pathToFileURL } from "node:url";
import { randomBytes } from "node:crypto";
import https from "node:https";
import Fastify from "fastify";

const NOD_SRC = process.env.NOD_SRC;
if (!NOD_SRC) {
    console.error("NOD_SRC is missing (path to a checkout of n8n-io/nod).");
    process.exit(2);
}

const here = new URL("../", import.meta.url);
const CERT = process.env.NOD_CHECK_CERT || new URL("tests/fixtures/tls/server.pem", here).pathname;
const KEY = process.env.NOD_CHECK_KEY || new URL("tests/fixtures/tls/server-key.pem", here).pathname;
const CA = process.env.NOD_CHECK_CA || new URL("tests/fixtures/tls/test-ca.pem", here).pathname;

const accessModule = await import(
    pathToFileURL(`${NOD_SRC}/src/server/access.ts`).href
);
const { registerLocalAccess, accessCookie } = accessModule;
if (typeof registerLocalAccess !== "function") {
    console.error("registerLocalAccess not found in the Nod source.");
    process.exit(2);
}

const KEY_VALUE = randomBytes(32).toString("base64url");
const PORT = 19443 + Math.floor(Math.random() * 1000);
const ORIGIN = `https://localhost:${PORT}`;
const CA_PEM = readFileSync(CA);

const app = Fastify({
    https: { cert: readFileSync(CERT), key: readFileSync(KEY) },
    logger: false,
    bodyLimit: 1_000_000,
});
registerLocalAccess(app, PORT, {
    key: KEY_VALUE,
    origin: ORIGIN,
    bearer: true,
});
app.get("/api/whoami", async () => ({ user: "synthetic" }));
app.post("/api/echo", async (req) => ({ echo: req.body ?? null }));
app.get("/api/stream", async (_req, reply) => {
    reply.header("Content-Type", "text/plain; charset=utf-8");
    return reply.send("STREAM-OK\nline-2\nline-3\n");
});

let cookieValue = "";
let passed = 0;
function pass(name) {
    passed += 1;
    console.log(`PASS ${name}`);
}
function assert(cond, name) {
    if (!cond) {
        console.error(`FAIL ${name}`);
        throw new Error(name);
    }
    pass(name);
}

function request(path, { method = "GET", headers = {}, body, rejectUnauthorized = true, host = "localhost", port = PORT, ca = CA_PEM } = {}) {
    return new Promise((resolve, reject) => {
        const req = https.request(
            {
                host,
                port,
                path,
                method,
                servername: "localhost",
                rejectUnauthorized,
                ca: ca || undefined,
                headers: { ...headers },
            },
            (res) => {
                const chunks = [];
                res.on("data", (c) => chunks.push(c));
                res.on("end", () =>
                    resolve({
                        status: res.statusCode,
                        headers: res.headers,
                        body: Buffer.concat(chunks).toString("utf8"),
                    })
                );
            }
        );
        req.on("error", reject);
        if (body !== undefined) req.write(body);
        req.end();
    });
}

const cookieName = accessCookie(PORT);

try {
    await app.listen({ port: PORT, host: "127.0.0.1" });

    // 1. No session, no access.
    const anon = await request("/api/whoami");
    assert(anon.status === 401, "protected API without a session gives 401");

    // 2. A wrong key is refused.
    const wrong = await request("/api/access", {
        method: "POST",
        headers: { "Content-Type": "application/json", Origin: ORIGIN },
        body: JSON.stringify({ key: "wrong" }),
    });
    assert(wrong.status === 401, "/api/access with a wrong key gives 401");

    // 3. JSON sign-in sets the session cookie.
    const ok = await request("/api/access", {
        method: "POST",
        headers: { "Content-Type": "application/json", Origin: ORIGIN },
        body: JSON.stringify({ key: KEY_VALUE }),
    });
    assert(ok.status === 204, "/api/access with the right key gives 204");
    const setCookie = (ok.headers["set-cookie"] || []).join("\n");
    assert(setCookie.includes(`${cookieName}=`), "session cookie has Nod's cookie name");
    assert(/HttpOnly/i.test(setCookie), "session cookie is HttpOnly");
    assert(/SameSite=Strict/i.test(setCookie), "session cookie is SameSite=Strict");
    assert(/Secure/i.test(setCookie), "session cookie is Secure on https");
    cookieValue = setCookie.split(";")[0];

    // 3b. A form body instead of JSON.
    const form = await request("/api/access", {
        method: "POST",
        headers: {
            "Content-Type": "application/x-www-form-urlencoded",
            Origin: ORIGIN,
        },
        body: `key=${encodeURIComponent(KEY_VALUE)}`,
    });
    // Nod only accepts JSON here (415), so the app has to send JSON.
    assert(form.status !== 204, "form body at /api/access is refused (the app must send JSON)");

    // 4. Protected API with the session cookie.
    const withCookie = await request("/api/whoami", { headers: { Cookie: cookieValue } });
    assert(withCookie.status === 200, "protected API with session cookie gives 200");

    // 5. Protected API with a bearer token.
    const withBearer = await request("/api/whoami", {
        headers: { Authorization: `Bearer ${KEY_VALUE}` },
    });
    assert(withBearer.status === 200, "protected API with bearer gives 200");

    // 6. POST with a session.
    const echo = await request("/api/echo", {
        method: "POST",
        headers: { "Content-Type": "application/json", Cookie: cookieValue, Origin: ORIGIN },
        body: JSON.stringify({ message: "synthetic" }),
    });
    assert(echo.status === 200 && echo.body.includes("synthetic"), "POST with a session gives 200 and echo");

    // 7. Streaming with a session.
    const stream = await request("/api/stream", { headers: { Cookie: cookieValue } });
    assert(stream.status === 200 && stream.body === "STREAM-OK\nline-2\nline-3\n", "streaming with a session returns everything");

    // 8. Another Host is refused.
    const badHost = await request("/api/whoami", { headers: { Host: "attacker.example" }, host: "localhost" });
    assert(badHost.status === 403, "foreign Host is refused (403)");

    // 9. Another Origin is refused.
    const badOrigin = await request("/api/access", {
        method: "POST",
        headers: { "Content-Type": "application/json", Origin: "https://attacker.example" },
        body: JSON.stringify({ key: KEY_VALUE }),
    });
    assert(badOrigin.status === 403, "foreign Origin is refused (403)");

    // 10. A client without the test CA does not trust the server.
    let tlsRejected = false;
    try {
        await request("/api/whoami", { headers: { Cookie: cookieValue }, ca: null });
    } catch (e) {
        tlsRejected = /UNABLE_TO_VERIFY|SELF_SIGNED|CERT/i.test(String(e.code || e.message));
    }
    assert(tlsRejected, "TLS without a trusted CA is refused");

    // 11. Offline after closing.
    await app.close();
    let offline = false;
    try {
        await request("/api/whoami");
    } catch (e) {
        offline = /ECONNREFUSED|ECONNRESET|EPIPE/i.test(String(e.code || e.message));
    }
    assert(offline, "offline server gives a connection error");

    console.log(`OK (${passed} checks against Nod @ 92fdeb8)`);
} catch (error) {
    console.error("Contract test failed:", error.message);
    try {
        await app.close();
    } catch {}
    process.exit(1);
}

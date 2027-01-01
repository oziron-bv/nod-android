# Nod fixture

`nod-fixture-server.mjs` is a small HTTPS server for the emulator tests. It copies the parts
of Nod the app depends on: Host and Origin checks, `POST /api/access` with an `HttpOnly;
Secure; SameSite=Strict` session cookie, a protected API and a page that shows
`NOD-FIXTURE-OK` only with a valid session. It contains no real data.

`scripts/emulator-test.sh` starts it with a random key and passes the address and key to the
tests as instrumentation arguments.

To run it by hand:

```bash
NOD_FIXTURE_CERT=tests/fixtures/tls/server.pem \
NOD_FIXTURE_KEY=tests/fixtures/tls/server-key.pem \
NOD_FIXTURE_TOKEN="$(openssl rand -hex 24)" \
node tests/fixtures/nod-fixture-server.mjs
```

# Nod Client for Android (unofficial)

A small open source Android app for your own [Nod](https://github.com/n8n-io/nod) server.
You enter your server address and access key once; after that the app opens your Nod, with
file upload, downloads and the microphone working like you expect on a phone.

> **Unofficial community project.** Not affiliated with, or endorsed by, n8n. Nod is
> developed by the [n8n-io/nod](https://github.com/n8n-io/nod) project.

Status: early version. It has automated tests on real emulators, but it has not had an independent
security audit. Your access key gives full access to your Nod, so read
[SECURITY.md](SECURITY.md) before you rely on it.

## How it works

The app shows the web interface that your own server already serves, inside a locked-down
WebView. It does not copy or change the Nod UI, and there is no extra backend, account,
analytics or advertising.

- **One server only.** The WebView loads nothing but the exact HTTPS address you entered.
  Other links open in your browser.
- **Key stored safely.** Encrypted with a key from the Android Keystore and kept out of
  Android backups.
- **Uploads and downloads** go through the Android file picker, so the app needs no storage
  permission.
- **Microphone** only for your own server, and only after you allow it. Never the camera.
- English and Dutch.

## Install

Android 7.0 or newer.

1. Download the APK from [Releases](https://github.com/oziron-bv/nod-android/releases).
2. Open it and allow your browser or file manager to install apps when Android asks.

Every release lists the SHA-256 of the APK and of the signing certificate. Check them with:

```bash
apksigner verify --print-certs nod-client-0.2.0.apk
```

## Connect

Your server has to be reachable over **HTTPS with a certificate your phone trusts**. Plain
`http://` and self-signed certificates are refused on purpose.

An easy way is [Tailscale](https://tailscale.com): install it on the server and the phone,
and let Tailscale Serve provide the certificate:

```bash
tailscale serve --bg --https=8443 http://127.0.0.1:4310
```

Your address is then `https://<machine>.<tailnet>.ts.net:8443`. Nod checks the host name of
each request, so use the same address in Nod's own self-hosting settings. Do not expose Nod
to the public internet just to use this app.

Then, in the app: enter the address and your Nod access key, and tap **Connect**. Use the
menu (⋮) to reload, change the server or see the version.

## Known limitations

- Only self-hosted Nod servers that you can reach over HTTPS; not the desktop app.
- No push notifications.
- When you leave the app, the session cookie is wiped for safety. Coming back signs in again
  and reopens the same page, but text you had not sent yet can be lost.
- Files from other origins (such as a CDN) are blocked.
- Problems with the mobile layout of the Nod pages belong in the Nod project.

## Build

JDK 17 or newer, the Android SDK (platform 35) and Gradle 8.9:

```bash
gradle assembleDebug          # debug APK
gradle testDebugUnitTest      # unit tests
gradle assembleRelease        # unsigned release APK
```

See [CONTRIBUTING.md](CONTRIBUTING.md) for the emulator tests.

## Contributing

Issues and pull requests are very welcome. Never put a real server address, access key or
personal data in an issue or screenshot. Report security problems privately, as described in
[SECURITY.md](SECURITY.md).

## License

[Apache License 2.0](LICENSE). The Nod server and its web interface have their own license
and are not part of this repository.

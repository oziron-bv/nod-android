# Security

## Reporting a problem

Use **Security → Report a vulnerability** on GitHub if you see that button. Otherwise open an
issue that only says you found a security problem, without the details, and we will arrange a
private way to talk. Never post real server addresses or access keys.

## What the app protects

The app holds two things that give full access to your Nod: the **access key** you enter and
the **session cookie** the server returns for it.

| Measure | Where |
| --- | --- |
| The key is stored encrypted (AES-GCM) with a key from the Android Keystore, in app-private storage | `SecretStore` |
| Android backup and device transfer are off | `AndroidManifest.xml` |
| HTTPS only; certificate errors are never skipped; release builds trust system CAs only | `ServerOrigin`, `MainActivity` |
| The key is only sent to `/api/access` on the exact origin you entered, never in a URL | `NodAccess` |
| The WebView loads that origin and nothing else; other https pages open in the browser, the rest is blocked | `NavigationPolicy` |
| Nod's 400-day cookie becomes a session cookie and is wiped from memory and disk on start and when the app leaves the screen | `CookiePolicy`, `SessionCookies` |
| Audio is granted to your own origin only; the camera never | `PermissionPolicy` |
| Downloads only from your own origin, with a cleaned file name | `DownloadPolicy`, `SafeFileName` |
| "Change server" wipes the key, the address, cookies and web storage | `SecretStores.wipeSession` |

Each row has tests in `app/src/test` or `app/src/androidTest`.

## Known risks

- There has been no independent audit.
- While a system screen that the app opened (such as the file picker) is on top, the cookie
  is kept so the upload can finish. If Android kills the app at that moment, a session cookie
  may stay in app-private storage until the next start.
- A rooted or compromised phone can read anything the app can read.
- The page that your server sends is trusted. The app cannot protect you from a compromised
  Nod server.
- The safety of your server, its certificate and your network is up to you.

## Releases

Official APKs are published only on the GitHub Releases page of this repository and are all
signed with the same certificate. Its SHA-256 is listed with every release. Do not install
copies from elsewhere.

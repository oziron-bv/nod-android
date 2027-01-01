# Contributing

Thanks for helping! Small, focused pull requests are easiest to review.

- Keep the app thin: it shows the Nod web interface and does not rebuild it.
- Anything that touches the key, the cookie, navigation or permissions needs a test.
- No analytics, trackers or extra backends.
- Text for users goes into `res/values/strings.xml` (English) and, if you can,
  `res/values-nl/strings.xml`. Other translations are welcome.
- Never commit real server addresses, keys or personal data.

## Tests

| What | How |
| --- | --- |
| Unit tests | `gradle testDebugUnitTest` |
| Emulator tests (API 35) | `scripts/emulator-test.sh <app.apk> <test.apk> 35` with a running emulator |
| Real Nod access code | `scripts/real-nod-check.mjs`, see the `real-nod` job |

The emulator tests talk to `tests/fixtures/nod-fixture-server.mjs`, a small server that
behaves like Nod where it matters, with a random key for every run. The `real-nod` job runs
the same assumptions against Nod's own access code at a fixed commit, so it shows when Nod
changes something the app relies on.

GitHub Actions runs all of this for every pull request.

#!/usr/bin/env bash
# Runs the emulator tests: install, a 20 second start test, and on API 35 the instrumentation
# tests against the synthetic Nod server in tests/fixtures. The key is random for every run and
# only reaches the tests as an instrumentation argument.
set -euo pipefail

APP_APK="${1:-app-debug.apk}"
TEST_APK="${2:-app-debug-androidTest.apk}"
API_LEVEL="${3:-35}"
PACKAGE="com.oziron.nod"
TEST_PACKAGE="com.oziron.nod.test"
RUNNER="androidx.test.runner.AndroidJUnitRunner"
FIXTURE_DIR="/tmp/nod-fixture"
ORIGIN="https://10.0.2.2:8443"
CHECK_ORIGIN="https://127.0.0.1:8443"

safe_logcat() {
  local status=$?
  trap - EXIT
  if [ "$status" -ne 0 ]; then
    echo "Emulator tests failed; filtered logcat:"
    adb exec-out screencap -p > /tmp/fail-screen.png 2>/dev/null || true
    adb shell uiautomator dump /sdcard/fail.xml >/dev/null 2>&1 || true
    adb pull /sdcard/fail.xml /tmp/fail-ui.xml >/dev/null 2>&1 || true
    adb logcat -d 2>/dev/null \
      | grep -aE 'FATAL EXCEPTION|AndroidRuntime|ScreenReport|TestRunner|chromium|cr_' \
      | grep -avE 'token|secret|password|Authorization|nod_session' \
      || true
    # Which window had focus, and was the keyboard still open?
    adb shell dumpsys window 2>/dev/null \
      | grep -aE 'mCurrentFocus|mFocusedApp' || true
    adb shell dumpsys input_method 2>/dev/null \
      | grep -aE 'mInputShown|mShowRequested|mCurMethodId' || true
    adb shell dumpsys package "$PACKAGE" 2>/dev/null \
      | grep -aA4 'RECORD_AUDIO' || true
  fi
  exit "$status"
}
trap safe_logcat EXIT

start_fixture() {
  mkdir -p "$FIXTURE_DIR"
  export NOD_FIXTURE_CERT="tests/fixtures/tls/server.pem"
  export NOD_FIXTURE_KEY="tests/fixtures/tls/server-key.pem"
  export NOD_FIXTURE_TOKEN
  NOD_FIXTURE_TOKEN="$(openssl rand -hex 24)"
  export NOD_FIXTURE_PORT=8443
  export NOD_FIXTURE_HOSTS="10.0.2.2:8443,localhost:8443,127.0.0.1:8443"
  export NOD_FIXTURE_ORIGINS="https://10.0.2.2:8443,https://localhost:8443,https://127.0.0.1:8443"
  node tests/fixtures/nod-fixture-server.mjs >"$FIXTURE_DIR/server.log" 2>&1 &
  FIXTURE_PID=$!
  for _ in $(seq 1 30); do
    if curl -sk --max-time 1 "$CHECK_ORIGIN/access" >/dev/null 2>&1; then
      return 0
    fi
    sleep 1
  done
  echo "The fixture did not start; log:"
  cat "$FIXTURE_DIR/server.log" || true
  exit 1
}

# Closes system dialogs such as "Pixel Launcher isn't responding". Such a window sits on top of
# the app and swallows every tap, so all UI tests would time out.
close_system_dialogs() {
  local attempt tap
  for attempt in 1 2 3 4 5; do
    adb shell uiautomator dump /sdcard/windows.xml >/dev/null 2>&1 || return 0
    adb pull /sdcard/windows.xml /tmp/windows.xml >/dev/null 2>&1 || return 0
    tap=$(python3 - /tmp/windows.xml <<'PY' || true
import re
import sys

try:
    tree = open(sys.argv[1], encoding='utf-8', errors='replace').read()
except OSError:
    sys.exit(0)

messages = ("isn't responding", "is not responding", "has stopped")
if not any(m in tree for m in messages):
    sys.exit(0)

for text in ("Wait", "Close app", "OK"):
    m = re.search(
        r'text="%s"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % re.escape(text),
        tree,
    )
    if m:
        x1, y1, x2, y2 = (int(v) for v in m.groups())
        print("%d %d" % ((x1 + x2) // 2, (y1 + y2) // 2))
        break
PY
)
    [ -z "$tap" ] && return 0
    echo "Closing a system dialog at ($tap)."
    # shellcheck disable=SC2086
    adb shell input tap $tap
    sleep 2
  done
}

echo "Waiting for the device..."
adb wait-for-device
adb shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 1; done'
adb shell settings put global hide_error_dialogs 1 >/dev/null 2>&1 || true
adb shell settings put global anr_show_background 0 >/dev/null 2>&1 || true
# Right after booting the device is still busy; starting at once provokes ANR dialogs.
sleep 15

start_fixture

echo "Installing the app and the tests..."
adb install -r -t "$APP_APK"
adb install -r -t "$TEST_APK"

echo "Start test (20 seconds)..."
adb shell am start -W -n "$PACKAGE/.MainActivity"
sleep 20
if ! adb shell pidof "$PACKAGE" >/dev/null 2>&1; then
  echo "The app is no longer running after 20 seconds."
  exit 1
fi
close_system_dialogs

if [ "$API_LEVEL" != "35" ]; then
  echo "API $API_LEVEL: install and start test passed."
  kill "$FIXTURE_PID" >/dev/null 2>&1 || true
  exit 0
fi

echo "Instrumentation tests against the fixture..."
# Revoking the permission inside the test kills the app, so do it here. The deny test runs before
# the allow test (alphabetical order in DeviceFlowTest).
adb shell pm revoke "$PACKAGE" android.permission.RECORD_AUDIO >/dev/null 2>&1 || true
# `pm revoke` also marks the permission as user-fixed, and then Android never asks again.
adb shell pm clear-permission-flags "$PACKAGE" android.permission.RECORD_AUDIO \
  user-set user-fixed >/dev/null 2>&1 || true
# A dialog that appeared during the start test would spoil the whole run.
close_system_dialogs
set +e
adb shell am instrument -w \
  -e nodOrigin "$ORIGIN" \
  -e nodToken "$NOD_FIXTURE_TOKEN" \
  "$TEST_PACKAGE/$RUNNER" > /tmp/instrumentation.txt 2>&1
INSTRUMENT_RC=$?
set -e
cat /tmp/instrumentation.txt

kill "$FIXTURE_PID" >/dev/null 2>&1 || true

if [ "$INSTRUMENT_RC" -ne 0 ]; then
  echo "am instrument returned $INSTRUMENT_RC"
  exit 1
fi
if grep -q 'FAILURES!!!' /tmp/instrumentation.txt; then
  echo "Instrumentation tests failed."
  exit 1
fi
# "OK" alone does not say how many tests ran, so check the exact number.
EXPECTED_TESTS="${EXPECTED_TESTS:-31}"
if ! grep -qE "^OK \(${EXPECTED_TESTS} tests?\)" /tmp/instrumentation.txt; then
  echo "Expected 'OK (${EXPECTED_TESTS} tests)'; found:"
  grep -aE '^(OK \(|Tests run|FAILURES)' /tmp/instrumentation.txt || true
  exit 1
fi

echo "Instrumentation tests passed: $(grep -aE '^OK \(' /tmp/instrumentation.txt | head -1)"

#!/usr/bin/env bash
# Starts the release build on the emulator and uses it once: fill in a server that does not
# answer, tap Connect and expect the "unreachable" message. The other tests use the debug build.
# The APK is signed here with a key that only exists for this run.
set -euo pipefail

UNSIGNED="$1"
PACKAGE="com.oziron.nod"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

TOOLS="$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -1)"
keytool -genkeypair -keystore "$WORK/key.p12" -storepass smoke-test -alias smoke \
  -keyalg RSA -keysize 2048 -validity 1 -dname "CN=smoke test" >/dev/null 2>&1
"$TOOLS/apksigner" sign --ks "$WORK/key.p12" --ks-pass pass:smoke-test --out "$WORK/app.apk" "$UNSIGNED"

dump() {
  adb shell uiautomator dump /sdcard/smoke.xml >/dev/null 2>&1 || return 0
  adb pull /sdcard/smoke.xml "$WORK/screen.xml" >/dev/null 2>&1 || true
}

# Prints the middle of the element with this text or description.
middle() {
  python3 - "$WORK/screen.xml" "$1" <<'PY'
import re
import sys

tree = open(sys.argv[1], encoding="utf-8", errors="replace").read()
for node in re.findall(r"<node [^>]*>", tree):
    if f'text="{sys.argv[2]}"' in node or f'content-desc="{sys.argv[2]}"' in node:
        x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
        if x2 > x1 and y2 > y1:
            print((x1 + x2) // 2, (y1 + y2) // 2)
            sys.exit(0)
sys.exit(1)
PY
}

tap() {
  local spot
  for _ in $(seq 1 20); do
    dump
    if spot="$(middle "$1")"; then
      # shellcheck disable=SC2086
      adb shell input tap $spot
      sleep 2
      return 0
    fi
    sleep 1
  done
  echo "Not on screen: $1"
  grep -oE '(text|content-desc)="[^"]+"' "$WORK/screen.xml" | head -40 || true
  exit 1
}

adb uninstall "$PACKAGE" >/dev/null 2>&1 || true
adb install "$WORK/app.apk"
adb shell am start -W -n "$PACKAGE/.MainActivity"
sleep 5

tap "Server address"
adb shell input text "https://127.0.0.1:59999"
tap "Access key"
adb shell input text "smoketest"
adb shell input keyevent 111
sleep 1
tap "Connect"

for _ in $(seq 1 30); do
  dump
  if grep -q "unreachable" "$WORK/screen.xml"; then
    echo "The release build starts and reports an unreachable server."
    exit 0
  fi
  sleep 1
done
echo "The release build did not report an unreachable server. On screen:"
grep -oE '(text|content-desc)="[^"]+"' "$WORK/screen.xml" | head -40 || true
adb logcat -d | grep -aE 'FATAL EXCEPTION|AndroidRuntime' | tail -20 || true
exit 1

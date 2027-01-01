#!/usr/bin/env python3
"""Checks that a release APK contains none of the debug-only parts."""
import sys
import zipfile


def main(path: str) -> int:
    with zipfile.ZipFile(path) as apk:
        names = apk.namelist()
        manifest = apk.read("AndroidManifest.xml")
        resources = apk.read("resources.arsc")

    def contains(data: bytes, text: str) -> bool:
        return text.encode("utf-8") in data or text.encode("utf-16-le") in data

    problems = []
    for text in ("testfiles", "PreviewActivity", "networkSecurityConfig", "debuggable"):
        if contains(manifest, text):
            problems.append(f"manifest contains '{text}'")
    if contains(resources, "nod_test_ca") or any(name.endswith(".pem") for name in names):
        problems.append("the test CA is in the APK")

    for problem in problems:
        print(f"ERROR: {problem}")
    if not problems:
        print("Release APK is clean: no test CA, test provider, preview activity or debug flag.")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))

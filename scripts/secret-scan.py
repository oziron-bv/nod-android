#!/usr/bin/env python3
"""Looks for obvious secrets. A safety net, not a replacement for a review. Prints only the
file and line number, never the value.
"""
import os
import re
import sys

SKIP_DIRS = {".git", "build", ".gradle", ".idea", "node_modules", "test-results"}
SKIP_EXT = {
    ".png", ".jpg", ".jpeg", ".gif", ".webp", ".ico", ".apk", ".jar",
    ".zip", ".pdf", ".so", ".class", ".dex", ".keystore", ".jks", ".pem",
}
PATTERNS = [
    re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----"),
    re.compile(r"ghp_[A-Za-z0-9]{36}"),
    re.compile(r"github_pat_[A-Za-z0-9_]{22,}"),
    re.compile(r"AKIA[0-9A-Z]{16}"),
    re.compile(r"client_secret\s*[:=]\s*[\"'][A-Za-z0-9._~-]{8,}[\"']", re.I),
    re.compile(r"api[_-]?key\s*[:=]\s*[\"'][A-Za-z0-9._~-]{16,}[\"']", re.I),
]


def text_files():
    for root, dirs, files in os.walk("."):
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
        for name in files:
            if os.path.splitext(name)[1].lower() in SKIP_EXT:
                continue
            yield os.path.join(root, name)


def main() -> int:
    hits = []
    for path in text_files():
        try:
            with open(path, encoding="utf-8", errors="ignore") as file:
                for number, line in enumerate(file, start=1):
                    if any(p.search(line) for p in PATTERNS):
                        hits.append((path, number))
        except OSError:
            continue

    if hits:
        print("Possible secrets found (values not shown):")
        for path, number in hits:
            print(f"- {path}:{number}")
        return 1

    print("No obvious secrets found.")
    return 0


if __name__ == "__main__":
    sys.exit(main())

#!/usr/bin/env python3
"""Run a Gradle command, retrying ONLY transient Maven/network failures.

Maven Central HTTP 429 killed APK builds twice (2026-12-29) with no code
fault. Retry up to 3 attempts with backoff when output shows 429 / 503 /
connection reset; real compile/test failures exit immediately, never
masked. Usage: gradle_retry.py -- <cmd...>
"""
import subprocess
import sys
import time

TRANSIENT = ("429", "too many requests", "503", "connection reset",
             "connection timed out", "read timed out", "502 bad gateway")
MAX_ATTEMPTS = 3
BACKOFF_SECONDS = (30, 60)


def is_transient(output: str) -> bool:
    low = output.lower()
    return any(marker in low for marker in TRANSIENT)


def main(argv):
    cmd = argv[argv.index("--") + 1:] if "--" in argv else argv[1:]
    if not cmd:
        print("usage: gradle_retry.py -- <cmd...>", file=sys.stderr)
        return 2
    for attempt in range(1, MAX_ATTEMPTS + 1):
        proc = subprocess.run(cmd, stdout=subprocess.PIPE,
                              stderr=subprocess.STDOUT, text=True)
        sys.stdout.write(proc.stdout)
        if proc.returncode == 0:
            return 0
        if attempt < MAX_ATTEMPTS and is_transient(proc.stdout):
            wait = BACKOFF_SECONDS[attempt - 1]
            print(f"::warning::Transient dependency failure (attempt "
                  f"{attempt}/{MAX_ATTEMPTS}); retrying in {wait}s")
            time.sleep(wait)
            continue
        return proc.returncode
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))

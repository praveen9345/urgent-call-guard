#!/usr/bin/env python3
"""Emulator deep test orchestrator (runs inside android-emulator-runner
script, emulator already booted with KVM).

Why not connectedDebugAndroidTest: it uninstalls app + test APK when it
finishes, so the missed-call injection after it would run with no app
installed. Here: install both APKs, grant special accesses, run each
instrumentation class explicitly (Audible last: leaves monitoring ON +
Silent), then inject 2 missed + 3rd call, then meminfo/logcat evidence.
APKs are built BEFORE the emulator starts (workflow step), so emulator
time is test time only. Pure parsing/package logic: deep_test_logic.py
(unit-tested). Exit non-zero if any stage fails; logs always collected.
"""
import os
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from deep_test_logic import (  # noqa: E402
    INSTRUMENT_CLASSES, PACKAGE, grant_commands, instrument_command,
    package_installed, parse_instrument_output,
)

APP_APK = "androidApp/build/outputs/apk/debug/androidApp-debug.apk"
TEST_APK = ("androidApp/build/outputs/apk/androidTest/debug/"
            "androidApp-debug-androidTest.apk")
LOG_DIR = "deep-test-logs"


def decode_output(data):
    if data is None:
        return ""
    if isinstance(data, bytes):
        return data.decode("utf-8", errors="replace")
    return str(data)


def run(cmd, check=True, print_full=False):
    print("+", " ".join(cmd), flush=True)
    proc = subprocess.run(cmd, capture_output=True)
    out = decode_output(proc.stdout) + decode_output(proc.stderr)
    # Call-injection stage: FULL output to job log. Tail-truncation hid
    # diagnostics in the artifact only (e11956b); never again.
    print(out if print_full else out[-4000:], flush=True)
    if check and proc.returncode != 0:
        raise SystemExit("FAILED (%d): %s" % (proc.returncode, " ".join(cmd)))
    return proc.returncode, out


def main():
    os.makedirs(LOG_DIR, exist_ok=True)
    failures = []
    try:
        for apk in (APP_APK, TEST_APK):
            if not os.path.isfile(apk):
                raise SystemExit("missing APK (build step first): " + apk)
        run(["adb", "wait-for-device"])
        run(["adb", "install", "-r", "-t", APP_APK])
        run(["adb", "install", "-r", "-t", TEST_APK])
        _, pm_out = run(["adb", "shell", "pm", "path", PACKAGE])
        if not package_installed(pm_out):
            raise SystemExit("package not installed: " + PACKAGE)
        for cmd in grant_commands():
            run(["adb", "shell"] + cmd, check=False)
        for cls in INSTRUMENT_CLASSES:
            _, out = run(["adb"] + instrument_command(cls), check=False)
            passed, summary = parse_instrument_output(out)
            print("INSTRUMENT %s: %s (%s)"
                  % (cls, "PASS" if passed else "FAIL", summary), flush=True)
            with open(os.path.join(LOG_DIR, cls + ".log"), "w", errors="replace") as fh:
                fh.write(out)
            if not passed:
                failures.append(cls)
        if not failures:
            code, out = run(["bash", "tools/deep_test/emulator_call_test.sh"],
                            check=False, print_full=True)
            with open(os.path.join(LOG_DIR, "emulator_call_test.log"),
                      "w", errors="replace") as fh:
                fh.write(out)
            if code != 0:
                failures.append("emulator_call_test.sh")
        else:
            print("SKIP call injection: instrumentation failed", flush=True)
    finally:
        # Evidence with the CORRECT package, whatever happened above.
        for name, cmd in [
            ("meminfo.log",
             ["adb", "shell", "dumpsys", "meminfo", PACKAGE]),
            ("notification.log",
             ["adb", "shell", "dumpsys", "notification", "--noredact"]),
            ("audio.log", ["adb", "shell", "dumpsys", "audio"]),
            ("logcat.log", ["adb", "logcat", "-d"]),
            ("zen.log", ["adb", "shell", "settings", "get", "global",
                         "zen_mode"]),
            ("dnd.log", ["adb", "shell", "cmd", "notification",
                         "get_dnd"]),
            ("app_files.log", ["adb", "shell", "run-as", PACKAGE,
                               "ls", "-R", "files", "databases",
                               "shared_prefs"]),
        ]:
            try:
                proc = subprocess.run(cmd, capture_output=True, timeout=60)
                with open(os.path.join(LOG_DIR, name), "w",
                          errors="replace") as fh:
                    fh.write(decode_output(proc.stdout)
                             + decode_output(proc.stderr))
            except Exception as exc:  # evidence only, never mask result
                print("evidence %s failed: %s" % (name, exc), flush=True)
        try:
            _, mem = run(["adb", "shell", "dumpsys", "meminfo", PACKAGE],
                         check=False)
            print("\n".join(mem.splitlines()[:30]), flush=True)
        except Exception as exc:  # evidence only, never mask result
            print("evidence meminfo print failed: %r" % (exc,), flush=True)
    if failures:
        raise SystemExit("DEEP TEST FAIL: " + ", ".join(failures))
    print("DEEP TEST PASS", flush=True)


if __name__ == "__main__":
    main()

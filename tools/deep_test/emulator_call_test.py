#!/usr/bin/env python3
"""2 missed -> ringer Normal, 3rd call rings. Verified injection:
every adb emu step checked (OK + ringing state + missed notification
poll + ringer poll), so failure says WHICH stage broke instead of a
bare exit 1 (run 52508453255). Parsers unit-tested in deep_test_logic."""
import subprocess
import sys
import time
import os

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from deep_test_logic import (  # noqa: E402
    PACKAGE, call_state, emu_command_ok, missed_notification_present,
    package_installed, ringer_mode_is_normal, urgent_notification_present,
)

NUM = "15551234567"


def adb(*args):
    proc = subprocess.run(["adb"] + list(args), capture_output=True,
                          text=True, timeout=60)
    out = (proc.stdout or "") + (proc.stderr or "")
    print("+ adb", " ".join(args), "->", out.strip()[:300], flush=True)
    return out


def adb_full(*args):
    proc = subprocess.run(["adb"] + list(args), capture_output=True,
                          text=True, timeout=60)
    out = (proc.stdout or "") + (proc.stderr or "")
    print("+ adb", " ".join(args), "->\n", out[-12000:], flush=True)
    return out


def poll(fn, timeout, label):
    deadline = time.time() + timeout
    while time.time() < deadline:
        if fn():
            print("POLL OK:", label, flush=True)
            return True
        time.sleep(2)
    print("POLL TIMEOUT:", label, flush=True)
    return False


def missed(n):
    out = adb("emu", "gsm", "call", NUM)
    if not emu_command_ok(out):
        print("FAIL injection: emu gsm call not OK", flush=True)
        return False
    if not poll(lambda: call_state(adb("shell", "dumpsys",
                                       "telephony.registry")) == 1,
                20, "call %d ringing" % n):
        print("FAIL injection: call never rang", flush=True)
        return False
    time.sleep(4)
    out = adb("emu", "gsm", "cancel", NUM)
    if not emu_command_ok(out):
        print("FAIL injection: emu gsm cancel not OK", flush=True)
        return False
    poll(lambda: call_state(adb("shell", "dumpsys",
                                "telephony.registry")) == 0,
         20, "call %d ended" % n)
    return poll(lambda: missed_notification_present(
        adb("shell", "dumpsys", "notification", "--noredact")),
        20, "missed notification %d" % n)


def main():
    if not package_installed(adb("shell", "pm", "path", PACKAGE)):
        print("FAIL package not installed:", PACKAGE)
        return 1
    print("== before (expect Silent) ==")
    adb("shell", "dumpsys", "audio")
    if not missed(1):
        return 1
    if not missed(2):
        return 1
    print("== after 2 missed: poll ringer Normal (async engine) ==")
    ok = poll(lambda: ringer_mode_is_normal(
        adb("shell", "dumpsys", "audio")), 25, "ringer Normal")
    dump = adb("shell", "dumpsys", "notification", "--noredact")
    print("urgent notification present:",
          urgent_notification_present(dump), flush=True)
    if not ok:
        print("FAIL ringer not Normal after 2 missed")
        # Full diagnostics, no guessing next run: audio/zen/notification
        # state + app history (debug build: run-as readable) + logcat.
        adb_full("shell", "dumpsys", "audio")
        adb("shell", "settings", "get", "global", "zen_mode")
        adb("shell", "cmd", "notification", "get_dnd")
        adb_full("shell", "dumpsys", "notification", "--noredact")
        adb("shell", "run-as", PACKAGE, "ls", "-R", "files", "databases",
            "shared_prefs")
        adb("shell", "run-as", PACKAGE, "cat",
            "files/datastore/urgent_call_guard_prefs.preferences_pb")
        adb_full("logcat", "-d")
        return 1
    print("PASS ringer Normal after 2 missed")
    print("== 3rd call ==")
    out = adb("emu", "gsm", "call", NUM)
    if not emu_command_ok(out):
        print("FAIL 3rd call injection")
        return 1
    ringing = poll(lambda: call_state(adb("shell", "dumpsys",
                                          "telephony.registry")) == 1,
                   20, "3rd call ringing")
    loud = ringer_mode_is_normal(adb("shell", "dumpsys", "audio"))
    adb("emu", "gsm", "cancel", NUM)
    print("3rd ringing=%s ringerNormal=%s" % (ringing, loud))
    return 0 if (ringing and loud) else 1


if __name__ == "__main__":
    raise SystemExit(main())

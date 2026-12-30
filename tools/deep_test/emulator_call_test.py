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
    LISTENER_COMPONENT, PACKAGE, audio_diagnostic_summary, call_state,
    emu_command_ok, listener_live, missed_notification_present,
    package_installed, ringer_mode_is_normal,
    ringer_mode_is_silent, urgent_notification_present,
)

NUM = "15551234567"


def decode_output(data):
    """ADB can return binary (DataStore .preferences_pb); never crash."""
    if data is None:
        return ""
    if isinstance(data, bytes):
        return data.decode("utf-8", errors="replace")
    return str(data)


def _adb(args, limit):
    proc = subprocess.run(["adb"] + list(args), capture_output=True,
                          timeout=60)
    out = decode_output(proc.stdout) + decode_output(proc.stderr)
    shown = out.strip()[:300] if limit == 300 else out[-limit:]
    print("+ adb", " ".join(args), "->", shown, flush=True)
    return out


def adb(*args):
    return _adb(args, 300)


def adb_full(*args):
    return _adb(args, 12000)


def adb_quiet(*args):
    """Full output, no dump printed; caller prints summary to job log."""
    proc = subprocess.run(["adb"] + list(args), capture_output=True,
                          timeout=60)
    return decode_output(proc.stdout) + decode_output(proc.stderr)


def run_diagnostics():
    """Evidence only: a diagnostic failure must never mask the real FAIL.
    Printed to stdout = JOB LOG, not artifact-only (e11956b lesson)."""
    print("== DIAGNOSTICS (job log) ==", flush=True)
    commands = [
        (adb_full, ("shell", "dumpsys", "audio")),
        (adb, ("shell", "settings", "get", "global", "zen_mode")),
        (adb, ("shell", "cmd", "notification", "get_dnd")),
        (adb_full, ("shell", "dumpsys", "notification", "--noredact")),
        (adb, ("shell", "run-as", PACKAGE, "ls", "-R", "files",
               "databases", "shared_prefs")),
        (adb, ("shell", "run-as", PACKAGE, "cat",
               "files/datastore/urgent_call_guard_prefs.preferences_pb")),
        (adb_full, ("logcat", "-d")),
    ]
    for fn, args in commands:
        try:
            fn(*args)
        except Exception as exc:  # diagnostics only; keep original failure
            print("DIAGNOSTIC ERROR (ignored): adb %s: %r"
                  % (" ".join(args), exc), flush=True)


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
    before = adb_quiet("shell", "dumpsys", "audio")
    print("DIAGNOSTIC before:", audio_diagnostic_summary(before), flush=True)
    if not ringer_mode_is_silent(before):
        print("FAIL before-state not Silent; test would prove nothing")
        run_diagnostics()
        return 1
    # Instrumentation finish kills the app process; listener rebind
    # can lag seconds. Never inject before it is LIVE again
    # (run 52705885351), else missed calls are counted by nobody.
    def _live():
        return listener_live(adb_quiet(
            "shell", "dumpsys", "notification", "--noredact"))
    if not poll(_live, 30, "notification listener live"):
        adb("shell", "cmd", "notification", "allow_listener",
            LISTENER_COMPONENT)
        if not poll(_live, 30, "notification listener live (rebind)"):
            print("FAIL notification listener never live")
            run_diagnostics()
            return 1
    if not missed(1):
        return 1
    if not missed(2):
        return 1
    print("== after 2 missed: poll ringer Normal (async engine) ==")
    def ringer_normal():
        dump = adb_quiet("shell", "dumpsys", "audio")
        print("DIAGNOSTIC poll:", audio_diagnostic_summary(dump), flush=True)
        return ringer_mode_is_normal(dump)
    ok = poll(ringer_normal, 25, "ringer Normal")
    dump = adb("shell", "dumpsys", "notification", "--noredact")
    print("urgent notification present:",
          urgent_notification_present(dump), flush=True)
    if not ok:
        print("FAIL ringer not Normal after 2 missed")
        # Full diagnostics, no guessing next run: audio/zen/notification
        # state + app history (debug build: run-as readable) + logcat.
        run_diagnostics()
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
    dump3 = adb_quiet("shell", "dumpsys", "audio")
    print("DIAGNOSTIC 3rd:", audio_diagnostic_summary(dump3), flush=True)
    loud = ringer_mode_is_normal(dump3)
    adb("emu", "gsm", "cancel", NUM)
    print("3rd ringing=%s ringerNormal=%s" % (ringing, loud))
    return 0 if (ringing and loud) else 1


if __name__ == "__main__":
    raise SystemExit(main())

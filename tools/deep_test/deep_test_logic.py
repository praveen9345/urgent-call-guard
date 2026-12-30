#!/usr/bin/env python3
"""Pure logic for the emulator deep test (unit-tested, no adb here).

Single source of truth for the package name: the Play applicationId is
com.aistudio.urgentcallguard.k7m2px — NOT com.urgentcallguard (that was
the bug in earlier dumpsys/grants). grant_commands() refuses any other
package so the mistake cannot silently come back.
"""
import re

PACKAGE = "com.aistudio.urgentcallguard.k7m2px"
TEST_PACKAGE = PACKAGE + ".test"
LISTENER_COMPONENT = PACKAGE + "/com.example.notification.MissedCallNotificationListener"
RUNNER = "androidx.test.runner.AndroidJUnitRunner"

# Explicit order: Audible last, it leaves monitoring ON + Silent for the
# missed-call injection script that runs after instrumentation.
INSTRUMENT_CLASSES = (
    "com.example.DeepPermissionInstrumentedTest",
    # Elderly text-size/nav (df7f459): needs fresh-install setup flow,
    # so before Audible completes setup/monitoring for call injection.
    "com.example.ElderlyUiInstrumentedTest",
    "com.example.AudibleCoreInstrumentedTest",
)


def _require_package(pkg):
    if pkg != PACKAGE:
        raise ValueError(
            "wrong package %r: deep test must use %s" % (pkg, PACKAGE))
    return pkg


def grant_commands(pkg=PACKAGE):
    """adb shell commands granting every special access, correct package."""
    _require_package(pkg)
    return [
        ["pm", "grant", pkg, "android.permission.POST_NOTIFICATIONS"],
        ["cmd", "notification", "allow_listener", LISTENER_COMPONENT],
        ["settings", "put", "secure", "enabled_notification_listeners",
         LISTENER_COMPONENT],
        ["cmd", "notification", "allow_dnd", pkg],
        ["dumpsys", "deviceidle", "whitelist", "+" + pkg],
    ]


def instrument_command(test_class, pkg=PACKAGE):
    """am instrument for one class; leaves the app installed afterwards
    (unlike connectedDebugAndroidTest, which uninstalls app + test APK,
    so the missed-call script after it would test nothing)."""
    _require_package(pkg)
    if test_class not in INSTRUMENT_CLASSES:
        raise ValueError("unknown deep-test class %r" % (test_class,))
    return ["shell", "am", "instrument", "-w", "-r",
            "-e", "class", test_class,
            TEST_PACKAGE + "/" + RUNNER]


def parse_instrument_output(text):
    """-> (passed, summary). am instrument exits 0 even on test failure,
    so the output text is the only reliable signal."""
    if not text or not text.strip():
        return False, "empty instrumentation output"
    if "FAILURES!!!" in text:
        m = re.search(r"Tests run:\s*(\d+),\s*Failures:\s*(\d+)", text)
        if m:
            return False, "Tests run: %s, Failures: %s" % m.groups()
        return False, "FAILURES!!! in instrumentation output"
    for marker in ("INSTRUMENTATION_FAILED", "Process crashed",
                   "INSTRUMENTATION_CODE: 0"):
        if marker in text:
            return False, marker
    m = re.search(r"\bOK \((\d+) tests?\)", text)
    if m:
        return True, "OK (%s tests)" % m.group(1)
    m = re.search(r"Tests run:\s*(\d+),\s*Failures:\s*0\b", text)
    if m:
        return True, "Tests run: %s, Failures: 0" % m.group(1)
    return False, "no OK marker in instrumentation output"


def ringer_mode(dumpsys_audio):
    """Reported ringer mode from dumpsys audio, or None.

    Real AOSP format (artifact run e11956b, audio.log) is a section:
        Ringer mode:
        - mode (internal) = NORMAL
        - mode (external) = NORMAL
        - zen mode:ZEN_MODE_OFF
    The old regex required "ringer mode: NORMAL" on one line, which
    NEVER matches that section -- the app had rung loud (external
    NORMAL, muted streams 0x0) while the harness polled to timeout.
    External is what AudioManager.getRingerMode() reports, so it wins
    over internal; legacy one-line shape kept for older dumps.
    """
    if not dumpsys_audio:
        return None
    for pattern in (r"mode\s*\(external\)\s*=\s*(NORMAL|SILENT|VIBRATE)\b",
                    r"ringer mode\s*[=:]\s*(NORMAL|SILENT|VIBRATE)\b",
                    r"mode\s*\(internal\)\s*=\s*(NORMAL|SILENT|VIBRATE)\b"):
        m = re.search(pattern, dumpsys_audio, re.IGNORECASE)
        if m:
            return m.group(1).upper()
    return None


def ringer_mode_is_normal(dumpsys_audio):
    return ringer_mode(dumpsys_audio) == "NORMAL"


def ringer_mode_is_silent(dumpsys_audio):
    return ringer_mode(dumpsys_audio) == "SILENT"


def audio_diagnostic_summary(dumpsys_audio):
    """One-line ringer/zen evidence for the JOB LOG (artifact alone hid
    the e11956b root cause). Pure parser, unit-tested."""
    if not dumpsys_audio:
        return "ringer=? zen=? muted=?"
    zen = re.search(r"zen mode\s*:\s*(\S+)", dumpsys_audio, re.IGNORECASE)
    muted = re.search(r"ringer mode muted streams\s*=\s*(\S+)",
                      dumpsys_audio, re.IGNORECASE)
    return "ringer=%s zen=%s muted=%s" % (
        ringer_mode(dumpsys_audio) or "?",
        zen.group(1) if zen else "?",
        muted.group(1) if muted else "?")


def package_installed(pm_path_output, pkg=PACKAGE):
    """`adb shell pm path <pkg>` prints package:/data/app/.../base.apk
    when installed, nothing when not."""
    _require_package(pkg)
    if not pm_path_output:
        return False
    return any(line.strip().startswith("package:")
               and line.strip().endswith(".apk")
               for line in pm_path_output.splitlines())


def emu_command_ok(output):
    """`adb emu gsm call` prints OK on success, KO:/error otherwise.
    Old script never checked, so failed injection looked like app fail."""
    if not output:
        return False
    text = output.strip().upper()
    return text.startswith("OK") or "\nOK" in text


def call_state(dumpsys_telephony):
    """mCallState: 0 idle, 1 ringing, 2 offhook. None if absent."""
    if not dumpsys_telephony:
        return None
    m = re.search(r"mCallState\s*=\s*(\d+)", dumpsys_telephony)
    return int(m.group(1)) if m else None


def missed_notification_present(dumpsys_notification):
    if not dumpsys_notification:
        return False
    return re.search(r"missed\s*call", dumpsys_notification,
                     re.IGNORECASE) is not None


def urgent_notification_present(dumpsys_notification, pkg=PACKAGE):
    _require_package(pkg)
    if not dumpsys_notification:
        return False
    # A live NotificationRecord from OUR package on an escalation
    # channel only. Channel DEFINITIONS (NotificationChannel{mId=
    # 'escalation_alert'...}) exist from first launch and made this
    # True with no escalation at all (run 52705885351); Protection
    # body "missed" did the same earlier (945b489).
    for line in dumpsys_notification.splitlines():
        if "NotificationRecord" in line and ("pkg=" + pkg) in line and \
                re.search(r"channel=(escalation_alert|emergency_ringing)",
                          line):
            return True
    return False


def listener_live(dumpsys_notification, component=LISTENER_COMPONENT):
    """True only if our listener is in the LIVE listeners section.

    Instrumentation finish kills the app process ("stop ... due to
    finished inst"); the listener rebinds seconds later. Injecting
    missed calls before rebind = notifications nobody counts
    (run 52705885351: active/processed empty, ringer stayed Silent).
    Allowed/enabled lists are NOT proof of a live binding.
    """
    if not dumpsys_notification:
        return False
    live = dumpsys_notification.split("Live notification listeners", 1)
    if len(live) < 2:
        return False
    section = live[1].split("Snoozed notification listeners", 1)[0]
    return ("ComponentInfo{" + component + "}") in section

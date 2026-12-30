#!/usr/bin/env python3
"""Unit tests for deep_test_logic (user rule: unit test every new code).
Run: python3 -m unittest discover -s tools/deep_test -p 'test_*.py'
Also run in deep-test-emulator.yml before the emulator starts."""
import os
import stat
import unittest

from deep_test_logic import (
    INSTRUMENT_CLASSES, LISTENER_COMPONENT, PACKAGE, TEST_PACKAGE,
    grant_commands, instrument_command, package_installed,
    call_state, emu_command_ok, missed_notification_present,
    audio_diagnostic_summary, parse_instrument_output, ringer_mode,
    ringer_mode_is_normal, ringer_mode_is_silent,
    listener_live, urgent_notification_present,
)


class PackageGuardTest(unittest.TestCase):
    def test_package_is_play_application_id(self):
        self.assertEqual(PACKAGE, "com.aistudio.urgentcallguard.k7m2px")
        self.assertEqual(TEST_PACKAGE, PACKAGE + ".test")
        self.assertTrue(LISTENER_COMPONENT.startswith(PACKAGE + "/"))

    def test_wrong_package_rejected_everywhere(self):
        with self.assertRaises(ValueError):
            grant_commands("com.urgentcallguard")
        with self.assertRaises(ValueError):
            package_installed("package:/x/base.apk", "com.urgentcallguard")
        with self.assertRaises(ValueError):
            instrument_command(INSTRUMENT_CLASSES[0], "com.urgentcallguard")


class GrantCommandsTest(unittest.TestCase):
    def test_all_special_accesses_correct_package(self):
        flat = [" ".join(c) for c in grant_commands()]
        joined = "\n".join(flat)
        self.assertIn("pm grant %s android.permission.POST_NOTIFICATIONS"
                      % PACKAGE, joined)
        self.assertIn("allow_listener " + LISTENER_COMPONENT, joined)
        self.assertIn("enabled_notification_listeners "
                      + LISTENER_COMPONENT, joined)
        self.assertIn("allow_dnd " + PACKAGE, joined)
        self.assertIn("deviceidle whitelist +" + PACKAGE, joined)
        # Regression: bare wrong package must never appear.
        self.assertNotIn(" com.urgentcallguard ", joined + " ")
        self.assertNotIn("com.urgentcallguard/", joined)


class InstrumentCommandTest(unittest.TestCase):
    def test_command_shape_and_order(self):
        self.assertEqual(
            INSTRUMENT_CLASSES[-1], "com.example.AudibleCoreInstrumentedTest",
            "Audible must run last: leaves monitoring ON + Silent")
        # Elderly text-size/nav needs the fresh-install setup flow,
        # so it runs before Audible completes setup (df7f459 check).
        self.assertIn("com.example.ElderlyUiInstrumentedTest",
                      INSTRUMENT_CLASSES)
        self.assertLess(
            INSTRUMENT_CLASSES.index("com.example.ElderlyUiInstrumentedTest"),
            INSTRUMENT_CLASSES.index("com.example.AudibleCoreInstrumentedTest"))
        for cls in INSTRUMENT_CLASSES:
            cmd = instrument_command(cls)
            self.assertEqual(cmd[:4], ["shell", "am", "instrument", "-w"])
            self.assertIn(cls, cmd)
            self.assertTrue(cmd[-1].startswith(TEST_PACKAGE + "/"))

    def test_unknown_class_rejected(self):
        with self.assertRaises(ValueError):
            instrument_command("com.example.NopeTest")


class ParseInstrumentOutputTest(unittest.TestCase):
    def test_ok(self):
        self.assertEqual(parse_instrument_output("OK (1 test)"),
                         (True, "OK (1 tests)"))
        self.assertTrue(parse_instrument_output(
            "Time: 12.3\n\nOK (2 tests)\n")[0])

    def test_failures_with_counts(self):
        passed, summary = parse_instrument_output(
            "FAILURES!!!\nTests run: 2,  Failures: 1")
        self.assertFalse(passed)
        self.assertEqual(summary, "Tests run: 2, Failures: 1")

    def test_failures_without_counts(self):
        self.assertFalse(parse_instrument_output("FAILURES!!!")[0])

    def test_crash_and_failed_markers(self):
        for text in ("INSTRUMENTATION_FAILED: x", "Process crashed.",
                     "INSTRUMENTATION_CODE: 0"):
            self.assertFalse(parse_instrument_output(text)[0], text)

    def test_tests_run_zero_failures(self):
        self.assertTrue(parse_instrument_output(
            "Tests run: 3,  Failures: 0")[0])

    def test_empty_and_garbage_fail(self):
        self.assertFalse(parse_instrument_output("")[0])
        self.assertFalse(parse_instrument_output("   \n")[0])
        self.assertFalse(parse_instrument_output("hello")[0])


class RingerModeTest(unittest.TestCase):
    def test_normal_variants(self):
        for text in ("Ringer mode = NORMAL", "ringer mode: NORMAL",
                     "RINGER MODE=NORMAL"):
            self.assertTrue(ringer_mode_is_normal(text), text)

    def test_silent_vibrate_empty(self):
        for text in ("Ringer mode = SILENT", "Ringer mode = VIBRATE",
                     "", None):
            self.assertFalse(ringer_mode_is_normal(text), text)

    # Real AOSP section from artifact e11956b audio.log: app HAD rung
    # loud; old one-line regex never matched, harness timed out.
    REAL_NORMAL = ("Ringer mode: \n"
                   "- ringer mode affected streams = 0x1a6\n"
                   "- ringer mode muted streams = 0x0\n"
                   "- mode (internal) = NORMAL\n"
                   "- mode (external) = NORMAL\n"
                   "- zen mode:ZEN_MODE_OFF\n")
    REAL_SILENT = ("Ringer mode: \n"
                   "- mode (internal) = SILENT\n"
                   "- mode (external) = SILENT\n"
                   "- zen mode:ZEN_MODE_IMPORTANT_INTERRUPTIONS\n"
                   "- ringer mode muted streams = 0x1a6\n")

    def test_real_aosp_section_normal(self):
        self.assertTrue(ringer_mode_is_normal(self.REAL_NORMAL))
        self.assertFalse(ringer_mode_is_silent(self.REAL_NORMAL))
        self.assertEqual("NORMAL", ringer_mode(self.REAL_NORMAL))

    def test_real_aosp_section_silent(self):
        self.assertFalse(ringer_mode_is_normal(self.REAL_SILENT))
        self.assertTrue(ringer_mode_is_silent(self.REAL_SILENT))

    def test_external_wins_over_internal(self):
        text = ("- mode (internal) = NORMAL\n"
                "- mode (external) = SILENT\n")
        self.assertFalse(ringer_mode_is_normal(text))
        self.assertTrue(ringer_mode_is_silent(text))

    def test_diagnostic_summary(self):
        self.assertEqual("ringer=NORMAL zen=ZEN_MODE_OFF muted=0x0",
                         audio_diagnostic_summary(self.REAL_NORMAL))
        self.assertEqual("ringer=? zen=? muted=?",
                         audio_diagnostic_summary(""))


class PackageInstalledTest(unittest.TestCase):
    def test_installed(self):
        self.assertTrue(package_installed(
            "package:/data/app/~~x/base.apk\n"))

    def test_not_installed(self):
        for text in ("", None, "Error: package not found"):
            self.assertFalse(package_installed(text), text)


class ExecutableBitTest(unittest.TestCase):
    """Regression run 52505938060: ./gradlew Permission denied (100644)."""

    def test_shebang_scripts_are_executable(self):
        root = os.path.join(os.path.dirname(__file__), "..", "..")
        scripts = [
            "gradlew",
            "tools/deep_test/deep_test_logic.py",
            "tools/deep_test/emulator_call_test.sh",
            "tools/deep_test/run_emulator_deep_test.py",
            "tools/deep_test/sauce_appium_test.py",
            "tools/deep_test/test_deep_test_logic.py",
        ]
        for rel in scripts:
            mode = os.stat(os.path.join(root, rel)).st_mode
            self.assertTrue(mode & stat.S_IXUSR, rel + " not executable")


if __name__ == "__main__":
    unittest.main()


class CallInjectionParserTest(unittest.TestCase):
    """Run 52508453255: bare exit 1, stage unknown. Parsers prove stage."""

    def test_emu_ok(self):
        self.assertTrue(emu_command_ok("OK"))
        self.assertTrue(emu_command_ok("OK\n"))
        self.assertFalse(emu_command_ok("KO: unknown command"))
        self.assertFalse(emu_command_ok(""))
        self.assertFalse(emu_command_ok(None))

    def test_call_state(self):
        self.assertEqual(call_state("mCallState=1"), 1)
        self.assertEqual(call_state("x mCallState = 0 y"), 0)
        self.assertEqual(call_state("mCallState=2"), 2)
        self.assertIsNone(call_state("nothing"))
        self.assertIsNone(call_state(""))

    def test_missed_and_urgent_notification(self):
        dump = "NotificationRecord pkg=%s Missed call" % PACKAGE
        self.assertTrue(missed_notification_present(dump))
        # Protection/missed text alone is NOT urgent (945b489 false True)
        self.assertFalse(urgent_notification_present(dump))
        esc = ("NotificationRecord(0x1: pkg=%s id=7 "
               "Notification(channel=escalation_alert" % PACKAGE)
        self.assertTrue(urgent_notification_present(esc))
        # Channel definition alone is NOT an urgent notification
        # (run 52705885351 false True).
        chan = ("NotificationChannel{mId='escalation_alert'} "
                "pkg=%s" % PACKAGE)
        self.assertFalse(urgent_notification_present(chan))
        self.assertFalse(missed_notification_present("hello"))
        self.assertFalse(urgent_notification_present("Missed call"))
        with self.assertRaises(ValueError):
            urgent_notification_present(dump, "com.urgentcallguard")


class ListenerLiveTest(unittest.TestCase):
    def test_live_section_only(self):
        comp = PACKAGE + "/com.example.notification.MissedCallNotificationListener"
        live = ("Live notification listeners (2):\n"
                "  ComponentInfo{%s} (user 0): proxy\n"
                "Snoozed notification listeners (0):" % comp)
        self.assertTrue(listener_live(live))
        allowed_only = ("Allowed notification listeners:\n  %s\n"
                        "Live notification listeners (1):\n"
                        "  ComponentInfo{other/x} (user 0): proxy\n"
                        "Snoozed notification listeners (0):" % comp)
        self.assertFalse(listener_live(allowed_only))
        self.assertFalse(listener_live(""))
        self.assertFalse(listener_live("no sections " + comp))

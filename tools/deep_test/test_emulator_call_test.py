import io
import subprocess
import unittest
from contextlib import redirect_stdout
from unittest import mock

import emulator_call_test as ect
import run_emulator_deep_test as orch


class BinaryDiagnosticsTest(unittest.TestCase):
    def test_adb_binary_datastore_decodes_with_replace(self):
        raw = b"\x08\x01prefs\xff\xfe\x80binary"
        proc = subprocess.CompletedProcess([], 0, stdout=raw, stderr=b"\xff")
        with mock.patch.object(ect.subprocess, "run", return_value=proc) as run:
            out = ect.adb("shell", "run-as", ect.PACKAGE, "cat",
                          "files/datastore/urgent_call_guard_prefs.preferences_pb")
        self.assertIn("prefs", out)
        self.assertIn("\ufffd", out)
        self.assertNotIn("text", run.call_args.kwargs)

    def test_adb_full_binary_never_raises_unicode_decode(self):
        proc = subprocess.CompletedProcess([], 0, stdout=b"\xff" * 20000,
                                           stderr=None)
        with mock.patch.object(ect.subprocess, "run", return_value=proc):
            self.assertIn("\ufffd", ect.adb_full("logcat", "-d"))

    def test_diagnostics_failure_never_masks_original_and_continues(self):
        calls = []

        def boom(*args):
            calls.append(args)
            raise UnicodeDecodeError("utf-8", b"\xff", 0, 1, "invalid")

        def ok(*args):
            calls.append(args)
            return "ok"

        with mock.patch.object(ect, "adb_full", side_effect=boom), \
                mock.patch.object(ect, "adb", side_effect=ok):
            self.assertIsNone(ect.run_diagnostics())
        # All 7 diagnostics attempted despite full-output failures.
        self.assertEqual(7, len(calls))

    def test_orchestrator_binary_output_decodes_with_replace(self):
        proc = subprocess.CompletedProcess([], 0, stdout=b"ok\xff",
                                           stderr=b"err\x80")
        with mock.patch.object(orch.subprocess, "run", return_value=proc):
            code, out = orch.run(["adb", "shell", "true"], check=False)
        self.assertEqual(0, code)
        self.assertIn("ok\ufffd", out)
        self.assertIn("err\ufffd", out)


class JobLogDiagnosticsTest(unittest.TestCase):
    def test_orchestrator_print_full_not_truncated(self):
        marker = "DIAGNOSTIC poll: ringer=NORMAL"
        proc = subprocess.CompletedProcess(
            [], 1, stdout=(marker + "\n" + "x" * 9000).encode(),
            stderr=b"")
        buf = io.StringIO()
        with mock.patch.object(orch.subprocess, "run", return_value=proc), \
                redirect_stdout(buf):
            orch.run(["bash", "tools/deep_test/emulator_call_test.sh"],
                     check=False, print_full=True)
        self.assertIn(marker, buf.getvalue())
        self.assertGreater(len(buf.getvalue()), 9000)

    def test_diagnostics_header_printed_to_stdout(self):
        buf = io.StringIO()
        with mock.patch.object(ect, "adb_full", return_value="ok"), \
                mock.patch.object(ect, "adb", return_value="ok"), \
                redirect_stdout(buf):
            ect.run_diagnostics()
        self.assertIn("DIAGNOSTICS (job log)", buf.getvalue())


if __name__ == "__main__":
    unittest.main()

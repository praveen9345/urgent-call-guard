#!/usr/bin/env python3
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gradle_retry


class GradleRetryTest(unittest.TestCase):
    def test_transient_markers(self):
        self.assertTrue(gradle_retry.is_transient(
            "Received status code 429 from server: Too Many Requests"))
        self.assertTrue(gradle_retry.is_transient("Connection reset"))
        self.assertTrue(gradle_retry.is_transient("503 Service Unavailable"))

    def test_real_failures_not_transient(self):
        self.assertFalse(gradle_retry.is_transient(
            "e: Unresolved reference: foo\nBUILD FAILED"))
        self.assertFalse(gradle_retry.is_transient(
            "129 tests completed, 1 failed"))

    def test_success_and_failure_exit_codes(self):
        self.assertEqual(0, gradle_retry.main(
            ["x", "--", sys.executable, "-c", "print('ok')"]))
        self.assertEqual(3, gradle_retry.main(
            ["x", "--", sys.executable, "-c",
             "import sys; print('compile error'); sys.exit(3)"]))

    def test_no_command_is_usage_error(self):
        self.assertEqual(2, gradle_retry.main(["x"]))


if __name__ == "__main__":
    unittest.main()

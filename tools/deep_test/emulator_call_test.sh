#!/usr/bin/env bash
# Wrapper: verified injection lives in emulator_call_test.py
# (unit-tested parsers; bare bash version hid which stage failed).
exec python3 "$(dirname "$0")/emulator_call_test.py" "$@"

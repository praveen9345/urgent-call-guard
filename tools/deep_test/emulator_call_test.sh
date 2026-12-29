#!/usr/bin/env bash
# Closest free proof of 2 missed -> 3rd rings loud.
# Prereq: AudibleCoreInstrumentedTest ran (grants + setup + monitoring ON,
# phone left Silent). Emulator simulated telephony creates real system
# incoming-call + missed-call notifications (no carrier/SIM/audio ear).
set -u
PKG=com.aistudio.urgentcallguard.k7m2px
NUM=15551234567
fail=0
audio() { adb shell dumpsys audio | grep -iE "ringer mode|STREAM_RING|STREAM_ALARM" | head -20; }
missed() {
  echo "== missed call $1 =="
  adb emu gsm call $NUM; sleep 6
  adb emu gsm cancel $NUM; sleep 6
  adb shell dumpsys notification --noredact | grep -iE "missed|urgent|Protection" | head -20 || true
}
if ! adb shell pm path "$PKG" | grep -q '^package:.*\.apk'; then
  echo "FAIL package not installed: $PKG"; exit 1
fi
echo "== before (expect Silent) =="; audio
missed 1
missed 2
echo "== after 2 missed (expect Normal + loud) =="; audio
adb shell dumpsys notification --noredact | grep -A3 -i "$PKG" | head -60 || true
if adb shell dumpsys audio | grep -qiE "ringer mode[[:space:]]*[=:][[:space:]]*NORMAL"; then
  echo "PASS ringer Normal after 2 missed"
else
  echo "FAIL ringer not Normal after 2 missed"; fail=1
fi
echo "== 3rd call =="
adb emu gsm call $NUM; sleep 6
adb shell dumpsys telephony.registry | grep -iE "mCallState|callState" | head -5 || true
audio
adb shell dumpsys audio > /tmp/audio_dump.txt || true
grep -iE "playback|ringtone|STREAM_RING" /tmp/audio_dump.txt | head -30 || true
adb emu gsm cancel $NUM; sleep 3
adb logcat -d | grep -iE "urgent|missed call counted|ring loud|FATAL|ANR" | tail -40 || true
exit $fail

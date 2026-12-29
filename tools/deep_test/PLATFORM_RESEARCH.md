# Free platform research: audible test + 2 missed -> 3rd loud (2026-12-29)

Need: real Android, grant notification-listener/DND/battery (ADB/settings),
incoming real calls/SIM or VoIP missed-call notifications, audio proof.

| Platform | Free | Real device | Settings/ADB special access | Real SIM calls | Audio proof | Verdict |
|---|---|---|---|---|---|---|
| Firebase Test Lab | Spark 5 physical + 10 virtual runs/day | yes | instrumentation shell grants | no SIM/dialer calls | logs/video only | closest physical |
| BrowserStack | 30m App Live trial | yes | limited | SIM SMS only, calls not supported | audio injection | no |
| LambdaTest/TestMu | 5x2m real sessions/mo | yes | limited | SIM OTP on paid Real Device Plus | limited | no |
| Kobiton | ~300m free account | yes | Appium | SIM calls only private devices | audio injection | try signup, public=no SIM |
| HeadSpin | trial by request | SIM 50+ locations | likely | yes SIM | audio-video KPIs | best real-call, not instant free |
| pCloudy | free trial | yes | limited | no public SIM proof | limited | no |
| Perfecto | 14d trial | yes | limited | private mainly | limited | no |
| Sauce | 28d/60m (have) | yes | settings blocked, shell allowlist | public no SIM; call audio not captured | app audio capture | partial done |
| TestingBot | 100m/28d no card | yes EU | unknown settings | no SIM proof | hear/record real Android 12+ audio | best next signup for audible |
| GitHub emulator | free | emulator | full adb grants | simulated telephony `adb emu gsm call/cancel` | audio state/dumpsys assertions | implemented closest proof |

## Conclusion
No instant free platform proves real carrier missed calls + audible ring.
Implemented: emulator simulated incoming calls (system telephony, missed-call
notifications) + ringer/volume/notification/audio-dump assertions.
Next free signups (browser, urgentcall93@gmail.com, no card):
1. TestingBot — audible Test sound on real Android, try Settings access.
2. Kobiton — 300m real device, check public settings/audio.
3. HeadSpin trial request — only route with real SIM calls if approved.
Credentials: env only (TESTINGBOT_KEY/SECRET, KOBITON_USERNAME/API_KEY,
HEADSPIN_API_TOKEN), never commit.

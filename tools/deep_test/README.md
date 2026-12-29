# Deep test route (free)

## Verdict
Sauce free live session blocks Settings, and Sauce public-device
`mobile: shell` is allowlist-only (am start/force-stop, pm clear, input,
ls/cp/mkdir/echo/grep/cut/pwd/dumpsys, getprop, animation scales,
appops REQUEST_INSTALL_PACKAGES). It excludes `settings put secure`,
`cmd notification allow_listener/allow_dnd`, `pm grant`,
`dumpsys deviceidle whitelist`. So notification-listener, DND policy and
battery exemption **cannot** be granted on Sauce free/public devices.
`appium:autoGrantPermissions` grants runtime permissions only
(POST_NOTIFICATIONS). `appium:permissions` is iOS-simulator only.

## Best free route (implemented)
1. **GitHub Actions emulator** — `.github/workflows/deep-test-emulator.yml`.
   KVM udev rule step is REQUIRED on Linux runners or the x86_64 emulator
   falls back to unsupported software CPU emulation and never boots
   (run 52504012449). APKs build before the emulator boots;
   `run_emulator_deep_test.py` installs app+test APKs, grants all special
   accesses, runs instrumentation classes explicitly (Audible last,
   leaves monitoring ON + Silent), then injects missed calls. NOT
   connectedDebugAndroidTest: that uninstalls the app afterwards.
   Package: `com.aistudio.urgentcallguard.k7m2px` everywhere
   (deep_test_logic.py guards it; unit tests in test_deep_test_logic.py).
2. **Sauce Appium** — `sauce_appium_test.py`: real-device UI smoke,
   autoGrantPermissions, Device Vitals (enable Instrumentation + Vitals in
   App Management → Settings first), video/logs. Env: SAUCE_USERNAME,
   SAUCE_ACCESS_KEY, SAUCE_APP, SAUCE_REGION=eu-central-1. Keep sessions
   short (60 trial minutes).
3. **Firebase Test Lab** (alternative): Spark free 10 virtual + 5 physical
   runs/day; same instrumentation APKs work there. Shutdown 2027-09-30.
   BrowserStack/LambdaTest: trials only, same special-access limits.

## Grant commands (emulator/local adb)
```
PKG=com.aistudio.urgentcallguard.k7m2px
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell cmd notification allow_listener $PKG/com.example.notification.MissedCallNotificationListener
adb shell settings put secure enabled_notification_listeners $PKG/com.example.notification.MissedCallNotificationListener
adb shell cmd notification allow_dnd $PKG
adb shell dumpsys deviceidle whitelist +$PKG
adb shell dumpsys meminfo $PKG
```

## What each route proves
| Check | Emulator CI | Sauce real | User phone |
|---|---|---|---|
| Setup/permissions granted | ✅ | partial (runtime only) | ✅ |
| Protection quiet, swipe | dump/logs | UI only | ✅ decisive |
| Test sound audible | audio-state assert ✅ (no ear) | ❌ audioSupport off | ✅ decisive |
| 2 missed → 3rd loud | simulated telephony ✅ | ❌ no SIM | ✅ decisive |
| Perf/memory/hang | meminfo/logcat | Vitals CPU/mem/responsiveness | ✅ |

See PLATFORM_RESEARCH.md. AudibleCoreInstrumentedTest + emulator_call_test.sh = closest free proof.

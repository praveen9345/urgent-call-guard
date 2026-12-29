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
1. **GitHub Actions emulator** — `.github/workflows/deep-test-emulator.yml`
   (manual dispatch only). Full adb shell grants all special accesses;
   `DeepPermissionInstrumentedTest` asserts the app sees listener + DND +
   POST_NOTIFICATIONS + battery exemption, launches, prints meminfo +
   notification dump. Free on public repo minutes.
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
adb shell pm grant <pkg> android.permission.POST_NOTIFICATIONS
adb shell cmd notification allow_listener <pkg>/com.example.notification.MissedCallNotificationListener
adb shell settings put secure enabled_notification_listeners <pkg>/com.example.notification.MissedCallNotificationListener
adb shell cmd notification allow_dnd <pkg>
adb shell dumpsys deviceidle whitelist +<pkg>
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

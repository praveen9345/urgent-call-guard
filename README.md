# Urgent Call

**Tagline:** Never miss an urgent repeated call.

Urgent Call is a fully offline, event-driven native Android utility built with Kotlin, Jetpack Compose, and Material 3. It protects users who accidentally leave their phone in **Silent** or **Vibrate** mode: if **2 genuine missed calls** from the user's trusted call sources (Phone dialer, WhatsApp, or WhatsApp Business) arrive within a rolling **15-minute** window, the app temporarily switches the ringer to **Normal** for up to **10 minutes**, then safely restores the previous Silent or Vibrate mode and enters a **30-minute** cooldown.

---

## Privacy Statement

> **All call detection and activity history stay on this device. Urgent Call does not upload notification or call information.**

- Zero `INTERNET` permission — completely offline.
- Zero `READ_CALL_LOG`, `READ_PHONE_STATE`, `READ_CONTACTS`, location, SMS, or accessibility permissions.
- Never stores phone numbers, contact names, caller identities, full notification titles, full notification text, or raw notification keys (`StatusBarNotification.key` is SHA-256 hashed before deduplication storage).
- Full details: **[PRIVACY_POLICY.md](PRIVACY_POLICY.md)**

---

## Architecture Overview

- **`model/`**: Platform-independent models (`AppSettings`, `ProtectionState`, `EmergencySession`, `MissedCallEvent`, `HistoryEntry`, `RingerModeState`, `DetectionResult`).
- **`database/` & `data/`**:
  - **Room (`AppDatabase`, `HistoryDao`, `HistoryEntity`)** for persistent chronological activity history, retention cleanup, and sanitized CSV/JSON export.
  - **Preferences DataStore (`DataStoreProvider`, `DataStorePreferencesRepository`)** instantiated once as a process-wide singleton for settings, rolling-window timestamps, SHA-256 deduplication records, active emergency session state, and cooldown timestamps.
- **`notification/`**:
  - `MissedCallNotificationListener` (`NotificationListenerService`) safely inspects incoming status bar notifications without crashing on null fields or storing private text.
  - `NotificationCallClassifier` & `MissedCallTextRules` distinguish genuine missed calls from incoming calls, ongoing calls, foreground-service notifications, group summaries, voicemails, and non-call notifications.
  - `NotificationDeduplicator` hashes `StatusBarNotification.key` with SHA-256, keeps up to 200 records for 24 hours, and prevents duplicate callback increments.
  - `AndroidDialerCandidateDetector` discovers installed/observed dialer apps and verifies selected call source availability.
  - `AndroidEmergencyNotifier` manages local channels and ongoing emergency notifications with an **End emergency mode** action.
- **`domain/`**:
  - `EscalationEngine`: Explicit `Mutex`-serialized state machine (`SetupRequired`, `ProtectionOff`, `Ready`, `CallProgress`, `EmergencyStarting`, `EmergencyRinging`, `Restoring`, `Cooldown`, `Error`).
  - `AndroidRingerController`: Uses `AudioManager` and `NotificationManager.isNotificationPolicyAccessGranted` with post-write verification; never rewrites full user DND rules.
  - `TestProtectionRunner`: Runs the 10-second verification without altering missed-call progress or starting a cooldown.
  - `AndroidRestorationScheduler`: Battery-efficient `AlarmManager` (`setAndAllowWhileIdle` / `setExactAndAllowWhileIdle`) + `JobScheduler` for 24-hour history retention pruning.
- **`worker/`**:
  - `RestorationReceiver`: Handles delayed restoration alarms, cooldown end alarms, and notification end actions.
  - `SystemEventRecoveryReceiver`: Minimal `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, and `TIMEZONE_CHANGED` receiver to evaluate expired emergency sessions or reschedule alarms after reboot.
  - `HistoryCleanupJobService`: Battery-efficient periodic cleanup job.
- **`ui/`**: Material 3 screens (`MainScreen`, `SetupScreen`, `HistoryScreen`, `SettingsScreen`, `TestProtectionScreen`) with full 26-language localization (including Nepali).

---

## Required Permissions & Reasons

1. **Notification Access (`BIND_NOTIFICATION_LISTENER_SERVICE`)** — Special system access allowing Urgent Call to observe `CATEGORY_CALL` notifications from the selected trusted phone/dialer app locally on-device.
2. **Do Not Disturb / Notification Policy Access (`ACCESS_NOTIFICATION_POLICY`)** — Special system access required by Android to switch ringer mode from Silent/Vibrate to Normal and restore it afterward.
3. **Post Notifications (`POST_NOTIFICATIONS`, Android 13+ optional)** — Used only to show Urgent Call's own ongoing emergency ringing notification (with an *End emergency mode* button) and permission alerts. Refusal is non-fatal to call detection.
4. **Boot Completed (`RECEIVE_BOOT_COMPLETED`)** — Minimal install-time permission so that if the device reboots during an active 10-minute emergency session, Urgent Call can safely restore Silent/Vibrate or reschedule the remaining timer.

---

## Setup, Build & Test Instructions

### Build Debug, Release APK & Release App Bundle (`.aab`) on Your Own Computer (Method B)

> **First-time local debug setup:** `debug.keystore` is gitignored. To run `assembleDebug` locally, decode `debug.keystore.base64` -> `debug.keystore` (see [PLAY_RELEASE_GUIDE.md](PLAY_RELEASE_GUIDE.md)). For release `.aab` builds, set `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` for your private `my-upload-key.jks` (or use Android Studio's **Build → Generate Signed App Bundle / APK**).

```bash
gradle :app:assembleDebug
gradle :app:assembleRelease
gradle :app:bundleRelease
```

- **Debug APK (local testing only):** `UrgentCall-v<versionName>-debug.apk`
- **Release APK (R8-shrunk & resource-shrunk):** `UrgentCall-v<versionName>-release.apk`
- **Release App Bundle (`.aab` for Google Play Internal Testing / Store):** `UrgentCall-v<versionName>-release.aab`

Run `gradle :app:bumpVersion` when incrementing `version.properties` for a new release.
For full **Method B** signing steps, GitHub push checklist, and Google Play release setup (preventing Android 12+ Play Protect sideload blocks), see **[PLAY_RELEASE_GUIDE.md](PLAY_RELEASE_GUIDE.md)**.

### Run All Unit & Robolectric UI Tests

```bash
gradle :app:testDebugUnitTest
```

---

## Known Android / OEM Limitations & Missed-Call Detection Notes

- **Manufacturer Dialer Differences:** Android does not enforce a universal missed-call notification structure across all OEMs. Different phone apps (Google Phone, AOSP Dialer, Samsung Phone, Xiaomi/MIUI Contacts, OnePlus Dialer) use different channel IDs, tags, extras, and localized text. Urgent Call combines structural `CATEGORY_CALL` checks (non-ongoing, non-foreground, non-fullscreen, non-`CallStyle` active/incoming) with channel/action/text signals and lets you select your exact trusted dialer.
- **Answered-Call Early Termination:** Without `READ_CALL_LOG` or `READ_PHONE_STATE` (intentionally omitted for privacy and Play Policy minimization), Android does not guarantee a reliable universal signal when a subsequent call is answered. Emergency mode therefore relies safely on the configured timer and the explicit **End Emergency Mode** button.
- **OEM Battery & Background Optimization:** Some manufacturers (e.g., Samsung, Xiaomi, OnePlus, Huawei, Oppo) aggressively restrict background services or alarms unless the app is set to **Unrestricted** battery usage.
- **OEM Ringer Mode Restrictions:** Some devices or DND priority configurations may refuse programmatic `AudioManager.ringerMode` changes. Urgent Call always re-reads `ringerMode` after writing and logs an explicit error in History if the change was refused.

---

## Physical Device Testing Checklist

Because emulators and JVM tests cannot verify real cellular notifications, OEM dialer formats, or hardware ringer policies, verify all 19 items on a physical Android phone:

1. Grant **Notification Access** in system Settings *(for sideloaded APKs on Android 13+: if the toggle is greyed out as "Controlled by restricted setting", tap **Open App Info** inside Urgent Call → **⋮** top-right menu → **Allow restricted settings**, then return and enable Notification Access)*.
2. Grant **DND / Notification Policy Access** in system Settings.
3. Select the real system dialer in **Choose call source**.
4. Run **Test Protection** (confirm 10s switch to Normal and safe restoration).
5. Put the phone in **Silent** mode.
6. Miss one real telephone call.
7. Confirm progress shows **1 of 2**.
8. Miss a second real call within 15 minutes.
9. Confirm the phone changes to **Normal** mode.
10. Confirm the **History** entries are accurate (and contain no private caller info).
11. Confirm a third call rings audibly.
12. Wait for the 10-minute emergency period to finish.
13. Confirm the previous **Silent** mode is safely restored.
14. Confirm **Cooldown** starts and finishes after 30 minutes.
15. Repeat the end-to-end test starting from **Vibrate** mode.
16. Test revoking Notification Access or DND Access (confirm **Setup Required** warning and non-crashing recovery).
17. Test manually changing the ringer during emergency mode (confirm automatic restoration skips overriding your manual choice).
18. Test force-stopping or restarting the app/device during emergency mode (confirm state recovery).
19. Test the manufacturer's battery-optimization behavior with the screen locked in Doze mode.

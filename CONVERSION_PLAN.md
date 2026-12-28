# UrgentCall Conversion Plan — Kotlin Multiplatform (exact same working)

Date: 2026-12-28 · Phase 1 (audit + plan). Source of truth: `original_v1/` (frozen, never edited).
User instruction: "proceed with convert with which you build exact same working."
Chosen path: **Kotlin Multiplatform (KMP)** — Android core stays Kotlin (identical behavior),
iOS later native Swift (AlarmKit/App Intents). NOT React Native (core stays native on both
platforms either way; RN would share only the simple UI while adding size/bridge risk).

## 1. Audit summary (2026-12-28, read-only)

- **47 main Kotlin files, 9,227 LOC** + 5 test files (1,641 LOC). Single Gradle module `:app`.
- Stack: Kotlin 2.2.10, AGP 9.1.1, Jetpack Compose + Material 3 (BOM 2024.09.00),
  Room 2.7.0 (KSP), DataStore Preferences 1.1.7, kotlinx-coroutines 1.10.2, Navigation Compose.
- SDK: minSdk 26, targetSdk 36, compileSdk 36.1. Namespace `com.example`,
  applicationId `com.aistudio.urgentcallguard.k7m2px`, version 1.0.29 / versionCode 29
  (`version.properties`, bump via `gradle :app:bumpVersion`).
- Packages: `ui` 14 files/4,491 LOC · `domain` 7/2,117 · `notification` 5/1,169 ·
  `data` 3/579 · `model` 8/344 · `database` 3/126 · `worker` 3/126 · `i18n` 1/146 · root 3.
- **26 locales** (`values` + 25 translations incl. `values-ne`, `values-zh-rCN/TW`), 250 strings each.
- Manifest permissions (only 3): `ACCESS_NOTIFICATION_POLICY`, `POST_NOTIFICATIONS`,
  `RECEIVE_BOOT_COMPLETED`. No INTERNET / READ_CALL_LOG / READ_PHONE_STATE / READ_CONTACTS.
  Components: MainActivity, `MissedCallNotificationListener` (NotificationListenerService),
  RestorationReceiver, SystemEventRecoveryReceiver (boot/package-replaced/time), HistoryCleanupJobService.
- CI already in project: `.github/workflows/build-release-aab.yml` + `build-release-apk.yml`
  (ubuntu, JDK 21 temurin, Gradle 9.3.1, `gradle :app:testDebugUnitTest`, then signed
  bundle/assemble; keystore decoded from GitHub Secrets, deleted after build).
  Repo per handoff: `praveen9345/urgent-call-guard`. **This VM has no Java/Android SDK** —
  all builds/tests run in GitHub Actions (or a future local JDK install).

### Core components (interface level)
- `domain/EscalationEngine` (1,510 LOC, **zero android/androidx imports**; only
  `java.util.UUID` + coroutines): constructor-injected interfaces — SettingsRepository,
  AppStateRepository, HistoryRepository, RingerController, PermissionStatusChecker,
  DialerDetector, RestorationScheduler, EmergencyNotifier, TimeProvider + pure
  NotificationCallClassifier/NotificationDeduplicator. API: `processNotification(snapshot)`,
  `onEmergencyTimerExpired`, `endEmergencyModeManually`, cooldown end/early-end,
  `resetProgress`, monitoring/dialer/settings updates, `refreshPermissionAndDialerHealth`,
  `onStateRecovery`, test-protection record/clear. Mutex-guarded.
- `domain/RingerController`: interface (`getCurrentRingerMode`, `hasDndPolicyAccess`,
  `setRingerModeNormal`, `restoreRingerMode`) + `AndroidRingerController` (AudioManager/
  NotificationManager). `domain/RestorationScheduler`: interface (schedule/cancel emergency
  + cooldown end, periodic cleanup) + Android impl (AlarmManager/JobScheduler).
  `domain/TestProtectionRunner` (235 LOC, pure Kotlin, StateFlow): `runTest`,
  `cancelAndRestore`, `resetResult`. `HistoryLogger`, `TimeProvider` pure.
  Only PermissionStatusChecker/RestorationScheduler/RingerController files touch Android APIs.
- `notification/MissedCallNotificationListener` (152 LOC): NotificationListenerService feeding
  snapshots to the engine. `NotificationCallClassifier` + `NotificationDeduplicator` are
  **pure Kotlin** (multilingual missed-call text rules). DialerCandidateDetector and
  EmergencyNotificationManager are Android-bound.
- Data: interfaces `SettingsRepository`/`ActiveEventRepository`/`AppStateRepository`
  (DataStore impl), `HistoryRepository` (Room impl: AppDatabase/HistoryDao/HistoryEntity).
  `model/` (8 files) is **100% pure Kotlin** — AppSettings defaults: 2 missed calls / 15 min
  window / 10 min emergency / 15 min cooldown / 90-day history; allowed values enforced in model.
- UI: Compose screens Main / Setup / Settings / History / TestProtection + navigation,
  MainViewModel/MainUiState, theme. Wiring: manual DI in `AppContainer` (no Hilt/Koin).
- **Tests = parity gate:** `EscalationEngineUnitTest` **39 tests** (trigger/no-trigger windows,
  dedup, rejected ongoing/incoming/non-call/untrusted, Silent/Vibrate/Normal, DND access,
  history records, restore Silent/Vibrate, manual-change skip, cooldown incl. 0 and mid-cooldown
  disable, recovery after restart, retention, test-protection isolation, WhatsApp voice/video,
  dialer promotion, multilingual detection, language tag) + `UrgentCallGuardUiTest` **18 Robolectric
  Compose tests** (setup flow, warnings, ready/emergency/cooldown cards, history, settings,
  WhatsApp add, language incl. Nepali, restricted-settings/battery helpers) + 3 template tests.
  Total 60 `@Test`. These passing **unchanged** after each phase is the exact-same-working proof.

## 2. Invariants — must never change
1. `applicationId = com.aistudio.urgentcallguard.k7m2px`; namespace `com.example`; app name "Urgent Call".
2. versionCode **> 29** for any Play release, only bumped at release time, never reset.
3. Signing: `my-upload-key.jks` + passwords stay **outside repo** (user PC + GitHub Secrets
   `ANDROID_KEYSTORE_BASE64`, `KEYSTORE_STORE_PASSWORD`, `KEYSTORE_KEY_PASSWORD`).
   `signingConfigs` and workflow secret handling untouched in behavior.
4. Privacy architecture: **no INTERNET**, no READ_CALL_LOG / READ_PHONE_STATE / READ_CONTACTS,
   no analytics/ads, zero stored phone numbers, 100% offline. Permission set stays the 3 above
   unless a phase explicitly justifies otherwise (none planned).
5. **26 languages**: every new UI string added to all `values*/strings.xml` (250 keys each today).
6. Behavior defaults/ranges (2–5 calls, 5–30 min window, emergency duration, cooldown, restore
   previous mode, never override manual ringer change) and detection rules (trusted dialer +
   WhatsApp/WhatsApp Business packages, dedup, multilingual text rules) unchanged.
7. `original_v1/` is frozen reference; all conversion work happens in `kmp/` (copy), so any
   phase can diff/revert against the shipped v1.0.29 source.
8. Keep `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` in `metadata.json` (per MIGRATION_HANDOFF.md).

## 3. Target architecture
```
kmp/
  shared/      KMP module: commonMain (pure Kotlin domain+model), commonTest (39 engine tests)
  androidApp/  existing :app moved as-is (Compose UI, Android impls, Room/DataStore, manifest)
  iosApp/      later: native Swift app consuming shared framework (AlarmKit/App Intents)
```

| Goes to `shared` (commonMain) | Stays Android-native (`androidApp`) | iOS-native Swift (later) |
|---|---|---|
| `model/` all 8 files | MissedCallNotificationListener service | Shortcuts notification-automation intake (iOS 27) |
| `EscalationEngine`, `HistoryLogger`, `TimeProvider`, `TestProtectionRunner` | `AndroidRingerController`, `AndroidRestorationScheduler`, PermissionStatusChecker impl | AlarmKit loud-alarm scheduling (replaces ringer flip — iOS has no such API) |
| `NotificationCallClassifier`, `NotificationDeduplicator`, MissedCallTextRules | DialerCandidateDetector, EmergencyNotificationManager | Emergency Bypass / Focus setup wizard |
| Interfaces: RingerController, RestorationScheduler, repositories, DialerDetector, EmergencyNotifier | Room (AppDatabase/Dao/Entity), DataStore impls, receivers, JobService | SwiftUI screens mirroring Compose UI; App Intents |
| AppSettings + rules/defaults | Compose UI + ViewModel, LocaleHelper, strings.xml ×26, manifest, AppContainer wiring | iOS localization from same 26-language copy |

Notes: `java.util.UUID` in engine/deduplicator → replace with expect/actual or a tiny common
UUID generator in Phase 3 (behavior-neutral, covered by tests). HistoryRepository file has
`java.*` imports — check/split interface vs Room impl when moving. Compose UI stays Android-only
(no Compose Multiplatform UI rewrite — that would risk exact behavior for zero user benefit;
iOS UI is SwiftUI later). Room/DataStore stay Android impls behind existing interfaces
(no SQLDelight migration — storage format on users' phones must not change).

## 4. Phased migration (parity gate every phase)
- **Phase 0 — Baseline (next):** copy `original_v1` → `kmp/androidApp` untouched; run existing
  GitHub workflow on the copy: `:app:testDebugUnitTest` 60/60 green + signed AAB builds.
  Gate: identical test results to shipped source. Also verify two zip gaps: `debug.keystore`
  referenced at rootDir but absent from zip, and secrets/google-services plugins applied with
  no `google-services.json` in zip — confirm CI behavior before changing anything.
- **Phase 1 — Audit + plan (this document).** Done 2026-12-28.
- **Phase 2 — KMP skeleton:** add `shared` KMP module (Kotlin 2.2.10 multiplatform plugin,
  androidTarget + iosArm64/iosSimulatorArm64 targets declared, no iOS code yet), wire
  `androidApp` to depend on it, move **nothing** yet. Gate: 60/60 tests + AAB build unchanged.
- **Phase 3 — Move pure code:** `model/` + classifier/deduplicator + HistoryLogger/TimeProvider
  into `shared/commonMain` (package names unchanged `com.example.*` to avoid import churn);
  UUID expect/actual. Gate: 60/60 tests unchanged, APK permission list identical.
- **Phase 4 — Move engine:** EscalationEngine + TestProtectionRunner + interfaces into shared;
  Android impls stay, AppContainer wiring unchanged in shape. Move 39 engine tests to
  `commonTest` (adjust only test-runner imports if forced; assertions byte-identical).
  Gate: 39/39 common tests + 18/18 UI tests + AAB; diff of behavior-affecting code = moves only.
- **Phase 5 — Android release candidate:** bump versionCode (>29) only when user approves a
  release (standing gate: next app version at 50 downloads); internal-track AAB from CI;
  on-device checklist (silent→normal→restore, WhatsApp, cooldown, reboot recovery, test mode).
  Gate: user device pass before any Play production rollout.
- **Phase 6 — iOS (only on user go):** Swift app + shared framework; Shortcuts intake →
  shared engine counting → AlarmKit alarm; honest copy "loud alarm after repeated missed
  calls" (exact ringer flip impossible on iOS). Needs Mac/cloud-Mac build + iOS 27 test iPhone;
  user has Apple developer account (stated 2026-12-28).

## 5. Build / CI route
No Java/Android SDK on this VM and no local build attempted. Route = project's existing
GitHub Actions: push `kmp/` to a branch of `praveen9345/urgent-call-guard` (user approval
required before any push), workflows run tests + signed AAB/APK with existing secrets.
Workflow edits limited to module path changes (`:app:` → `:androidApp:`) in Phase 2, reviewed
as diffs. Alternative if GitHub route is unavailable: install JDK 21 + Android SDK on VM
(heavy, ~GBs) — only if user asks.

## 6. Risks to exact behavior
- **Silent behavior drift during moves** — mitigated by frozen `original_v1`, move-only diffs,
  60-test parity gate per phase, package names unchanged.
- **KMP/AGP version friction** (AGP 9.1.1 + Kotlin 2.2.10 multiplatform plugin) — Phase 2 is
  deliberately code-free so a plugin clash surfaces before any code moves; fallback: keep
  single-module Android and extract shared as plain Kotlin/JVM module until versions align.
- **Storage format change** breaking existing installs — Room/DataStore impls and schemas
  untouched; no database migration in any phase.
- **Signing/version mistakes** — invariants §2; keystore never enters repo/VM; versionCode
  bump only at approved release.
- **Notification-listener fragility** (OEM dialer packages, WhatsApp notification formats) —
  classifier/deduplicator move verbatim; multilingual test #38 guards regressions.
- **iOS expectation gap** — iOS cannot flip Silent→Normal; approximation only (AlarmKit alarm).
  Never market iOS as identical behavior.
- **Missing zip artifacts** (`debug.keystore`, `google-services.json`) — verify in Phase 0
  baseline CI before assuming the copy builds like the original.

## 7. Phase 2 first concrete task
Phase 0+2 combined, one CI-verifiable step: copy `original_v1` into `kmp/androidApp`
(untouched), add empty `shared` KMP module + settings include, update workflow module paths,
and get a green GitHub Actions run (60/60 tests + signed AAB) on a branch — **requires user
approval to push to GitHub**; until then, prepare the copy + module files locally only.

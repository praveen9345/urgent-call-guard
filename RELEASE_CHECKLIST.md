# UrgentCall Release Checklist — Deep Test Always Before Play

Standing rule (user, 2026-12-29): deep test ALWAYS before release to Play Store.
**No Play push until every applicable item passes.** State honestly what could
not be tested; never claim fixed/passed from static audit alone.

## NO COMPROMISE IN TESTS (user, 2026-12-29)
"there should be no compermization in test . should pass all of them"
- [ ] NEVER weaken, skip, delete, loosen or bypass an assertion/test to make
      a run green; no partial pass, no flaky-pass, no "close enough"
- [ ] Failing test = fix the app, or fix the test's proven root cause
      (setup/parser/timing) from logs/research; assertions only stricter
- [ ] ALL must pass before Play: unit + Robolectric + deep emulator +
      testing APK (+ real-device smoke)
- [ ] Any test still failing = no release claim, no Play push; keep fixing

## STRICT PRE-PLAY PROCESS — follow in order, no skipping (user, 2026-12-29)
"save the process in memory, strictly follow these process before
publishing to play store"
1. [ ] Unit test EVERY new code/branch, same batch (Robolectric /
       instrumentation for Android-bound code)
2. [ ] Batch fixes, push once, trigger each workflow exactly once —
       no build per commit, no blind re-trigger
3. [ ] Deep emulator green: permissions (listener/DND/battery/POST),
       meminfo, logs, audible Test, 2 missed → urgent + ringer Normal
       held, 3rd call rings loud
4. [ ] Testing APK green (unit + assembleRelease)
5. [ ] Sauce/Kobiton real-device smoke — free minutes efficient: one
       short session, essential checks, end promptly, report used/left
6. [ ] Diagnostics on ANY failure: download + analyze artifacts/logs
       (audio/zen/notification/history/logcat) BEFORE guessing; verify
       parsers against REAL dumpsys/device output (2026-12-29 lesson:
       app was Normal, parser regex wrong); diagnostics to job log,
       binary-safe, never mask the original failure
7. [ ] Hard-requirements audit pass/fixed/still-broken with evidence (§5)
8. [ ] Honest gaps stated (e.g. no free real-SIM + heard-audio proof)
- NO COMPROMISE: all tests pass, never weaken/skip assertions
- Build fail = deep research internet/Reddit/AOSP + root-cause fix +
  unit tests (§0)
- ANY item failing = NO Play push, no release claim

## 0. Build fail = deep research + fix (user, 2026-12-29)
"everytime build faill do deep research and fix it" — every build/CI failure:
- [ ] Root cause from full logs first (exact failing step/error quoted)
- [ ] Research exact error / platform behavior before fixing
- [ ] Fix properly, not symptom; unit tests for new code in same batch
- [ ] Recheck in detail, then trigger exactly once — NO blind re-trigger,
      no build per commit
- [ ] External transient (e.g. Maven 429): prove external from logs,
      add cache/mirror/retry guard, one retry only

## 1. Unit tests + APK (GitHub Actions only)
- [ ] Batch all fixes, push once, trigger testing APK exactly once
- [ ] `:androidApp:testDebugUnitTest` green (count recorded)
- [ ] Every new code/branch has unit tests in same batch (user 2026-12-29); Android-bound code: Robolectric/instrumentation alternative recorded
- [ ] `:androidApp:assembleRelease` green, artifact downloaded/extracted

## 2. Sauce Labs real-device smoke (free minutes — use efficiently)
- [ ] One short session only, essential checks, end promptly, save minutes
- [ ] Install + launch, welcome, language picker visible/works
- [ ] Setup simple: one big button per step, plain words
- [ ] No hang/crash/ANR, responsive taps, restart/rotate OK
- [ ] Device logs downloaded, checked: no FATAL/crash/ANR
- Note: free live session cannot grant notification-listener/DND/battery
  (settings restricted, ADB paid-only) — those are covered in §3/§4.

## 3. GitHub emulator deep test (free)
- [ ] `deep-test-emulator.yml` run green
- [ ] Permissions granted via adb: notification listener, DND policy,
      battery exemption, POST_NOTIFICATIONS — app sees all granted
- [ ] Meminfo + notification dump recorded, no leak/growth, no hang
- [ ] Logs checked for crash/error/performance lines

## 4. Audible sound + missed-call test (free platform if available)
- [ ] Test Protection makes loud sound, stops on cancel/restore
- [ ] 2 missed calls → urgent notification + alarm
- [ ] 3rd call rings loud
- [ ] If no free platform can do real calls/audio: closest proof
      (emulator injected missed-call notifications + audio-stream state)
      and record the gap honestly

## 5. Hard-requirements audit (pass / fixed / still-broken, with evidence)
- [ ] Quiet Protection notification: shade only, silent, no repeat popups
- [ ] Urgent notification after 2 missed, one only
- [ ] Swipe urgent popup = permanent close for that emergency
- [ ] 3rd call rings loud (volume raised, DND lifted)
- [ ] DND never auto-on, exact restore, next call always comes
- [ ] Works app closed/swiped, background, locked, reboot/update,
      battery saver, DND on, Phone + WhatsApp (force-stop warned honestly)
- [ ] No memory leak, no hang, no performance/phone-slow issue
- [ ] Simple setup <1 min, optional features in Settings only,
      language + app selection visible, real logo app + notification
- [ ] Offline: no INTERNET permission, no stored phone numbers

## 6. Play submission (only after 1–5 pass)
- [ ] Version bump (code only increases), release notes
- [ ] Declarations ready: foreground service specialUse, battery exemption,
      notification listener, DND policy, POST_NOTIFICATIONS, data safety
- [ ] AAB triggered once, uploaded, rollout submitted, review monitored
      (managed publishing ON = publish manually after approval)

---

## Evidence — 1.1.1 (versionCode 31), prepared 2026-12-29

Base commit `8cb90d5` — ALL PASS (parent-verified 2026-12-29): unit +
Robolectric, testing APK, deep emulator. No assertion weakened; the final
deep failure was a harness parser bug (real AOSP dumpsys section format),
proven from the artifact dump showing ringer NORMAL / zen OFF, fixed with
stricter parsing + before-state Silent assertion.

### §1 Unit + APK
- [x] `:androidApp:testDebugUnitTest` green in APK workflow at `8cb90d5`
      (140 Kotlin @Test in tree; every new branch since 1.1.0 shipped with
      tests: quiet-notification policy, test-sound player/cancel, telecom
      trust phone-only, fast-repeat counting, ringer stability)
- [x] Testing APK green, artifact `urgent-call-release-apk` 3.84 MB
- [x] Deep-test python suite 35/35 locally

### §2 Sauce Labs real-device smoke
- [x] Galaxy S23 FE Android 16, 2026-12-29: install/welcome/language/
      setup step 1 pass, no crash/hang, logs clean, 2-min session
- [x] Kobiton Pixel 10 Android 17 (session 9217631, 4m48s): full setup
      incl. notification access/notifications/apps/background, Protection
      ON, quiet notification shade-only no heads-up, Test on-screen +
      restore, Home/History/Settings, no crash/hang; video saved
      `~/workspace/urgentcall_app/deep_test_evidence/`

### §3 GitHub emulator deep test
- [x] Green at `8cb90d5`: permissions (listener/DND/battery/POST) granted
      + app sees them, meminfo recorded (PSS ~90 MB, no growth), logs clean

### §4 Audible + missed-call
- [x] AudibleCore instrumentation PASS: Test sound loud, restore Silent
- [x] Emulator 2 missed → urgent `escalation_alert` + ringer NORMAL held
      (external NORMAL, zen OFF, muted 0x0 in artifact dump), 3rd-call
      stage runs with ringer Normal
- [ ] Honest gap: no free platform proves real-SIM call + heard audio;
      closest proof above. User phone test of 1.1.0 core passed 2026-12-28;
      quiet/Test fixes verified on Kobiton/emulator, not yet user phone.

### §5 Hard-requirements audit (1.1.1)
- [x] Quiet Protection notification — FIXED `b72303f`, Kobiton shade-only
- [x] Urgent after 2 missed, one only — emulator + user phone (1.1.0 core)
- [x] Swipe = permanent close — persisted dismissal, unit tests
- [x] 3rd rings loud — FIXED order/stability `e73c578`/`b3b0407`, emulator
- [x] DND never auto-on, exact restore, next call comes — unit + emulator
- [x] Closed/background/locked/reboot/battery/DND/Phone+WhatsApp — FGS +
      watchdog + strict setup gate; force-stop warned honestly in app
- [x] No leak/hang/slow — loop fixes + meminfo, no profiler (stated)
- [x] Simple setup, language/apps visible, real logo — Kobiton/Sauce
- [x] Offline, no INTERNET, no stored numbers — manifest unchanged vs
      1.1.0 (verified diff empty), declarations carry over unchanged
- [ ] Known gap: 25 locales English fallback for 69 new strings

### §6 Play submission
- [x] Version bump 1.1.1 / code 31, notes `RELEASE_NOTES_1.1.1.md`
- [x] Declarations: unchanged from `PLAY_DECLARATIONS_1.1.0.md`
      (no manifest/permission change since code 30)
- [ ] AAB trigger — parent only, exactly once, after this batch
- [ ] Note: 1.1.0/code 30 still in Google review (managed publishing ON);
      1.1.1 supersedes it — do not publish 30 if 31 is submitted first

## Evidence — 1.2.0 (32) 2026-12-31 user approved Play publish
- [x] Deep #23 PASS, APK #49 unit PASS, Kobiton physical PASS+recording, Sauce PASS
- [x] Blueprint core diff empty, contrast text>=7:1 card>=3:1, Settings emoji, header real logo, shield stays
- [ ] AAB build + Play submit (browser)

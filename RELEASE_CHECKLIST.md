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

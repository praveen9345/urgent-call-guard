# UrgentCall Working Blueprint — LOCKED

**User phone test 2026-12-30: installed from Play Store, tested, works
perfectly. User: "lock this code as working blue print. do not break
after this."**

- Release: **1.1.1 / versionCode 31**
- Code commit (all tests pass): **`8cb90d5`**
- Release-prep commit (version/notes/checklist only, code identical):
  **`8a739d7`** — tagged **`v1.1.1-working-blueprint`**
- Evidence: `RELEASE_CHECKLIST.md` §Evidence 1.1.1; unit + Robolectric,
  testing APK, deep emulator (permissions, audible Test, 2 missed →
  urgent + ringer NORMAL held, 3rd ringing Normal), Sauce + Kobiton
  real-device smoke, user Play-install phone test perfect 2026-12-30.

## Invariants — do not break

1. Core: Silent/Vibrate + 2 missed calls (default, 15 min) → urgent
   alarm + one urgent notification, ringer Normal, 3rd call rings loud,
   Silent restores; cooldown; never override a manual ringer change.
2. Works app closed/swiped, background, locked, after reboot/update,
   battery saver, DND on; Phone + WhatsApp (+ selected calling apps).
   Force-stop is Android-impossible — warned honestly, never claimed.
3. Setup strictly gates every needed permission (notification access,
   DND policy, notifications, background/battery). Never claim
   protected when a permission is missing. No silent failure:
   foreground service + watchdog + health warnings.
4. Protection notification visible but QUIET: shade only, no heads-up
   popups, no repeat popups. Urgent popup swipe = permanent close for
   that emergency; exactly one urgent notification.
5. DND never auto-on; next call always comes; exact ringer/DND restore.
   Ringer flip order + stability window (`e73c578`/`b3b0407`) is proven
   — do not reorder casually.
6. Test Protection sounds loud and restores.
7. Fast repeats count (call-ended proof immediate; fingerprint ≥5s);
   system telecom missed-call notifications trusted phone-only.
8. No memory leak, no hang, no phone-slow: no main-thread sleeps, no
   repost/rebind loops, bounded work, scopes cancelled.
9. Simple <1-min elderly-friendly setup; optional features in Settings
   only; visible language selection + app selection; real logo.
10. 100% offline: no INTERNET permission, no ads/tracking, zero stored
    phone numbers. applicationId `com.aistudio.urgentcallguard.k7m2px`
    and signing never change. 26 languages.

## Change rules after this lock

- Any change: unit test every new code/branch same batch; batch push
  once, trigger each workflow exactly once; deep emulator + testing
  APK + Sauce/Kobiton smoke all pass; hard-requirements audit with
  evidence; honest gaps stated. **Any fail = no Play push.**
- No compromise in tests: never weaken/skip/delete assertions to go
  green. Build fail = deep research (internet/Reddit/AOSP) + root-cause
  fix. Parsers verified against real dumpsys/device output; diagnostics
  to job log, binary-safe, never mask the original failure.
- If a change risks an invariant above, diff against this blueprint
  first and prove the invariant still holds before release.
- Known gap at lock: 25 locales English fallback for 69 new strings.

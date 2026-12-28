# UrgentCall KMP — scaffold (Phase 1, structure only)

Conversion of the shipped Android app (v1.0.29, Google AI Studio origin) to
Kotlin Multiplatform with **exact same working**. Full plan, invariants and
parity gates: [`../CONVERSION_PLAN.md`](../CONVERSION_PLAN.md).
Frozen reference source: [`../original_v1/`](../original_v1/) — never edited.

## Layout

```
kmp/
  shared/      Kotlin Multiplatform module (to be created in Phase 2)
    src/
      commonMain/kotlin/   pure domain + model (EscalationEngine, classifier,
                           deduplicator, AppSettings, interfaces) — Phase 3/4
      commonTest/kotlin/   39 EscalationEngine tests, assertions unchanged — Phase 4
  androidApp/  existing Android :app copied as-is in Phase 0 (Compose UI,
               notification listener, ringer/scheduler Android impls,
               Room/DataStore, manifest, strings.xml ×26). Stays Kotlin;
               applicationId com.aistudio.urgentcallguard.k7m2px unchanged.
  iosApp/      later, only on user go: native Swift app (SwiftUI + AlarmKit +
               App Intents/Shortcuts intake) consuming the shared framework.
               iOS cannot flip Silent→Normal; honest approximation is a loud
               AlarmKit alarm after repeated missed calls.
```

## Status

- Phase 1 (2026-12-28): audit + plan + this scaffold.
- Phase 0+2 local prep (2026-12-28): `androidApp/` copied verbatim from
  `original_v1/app` (52/52 Kotlin files checksum-identical), empty `shared`
  KMP module added and wired, workflows updated to `:androidApp:`.
  Detail: [`../PHASE2_LOCAL_PREP.md`](../PHASE2_LOCAL_PREP.md).
- Next: push to a GitHub branch (user approval required) and verify in CI:
  59/59 unit tests + signed AAB. This VM has no Java/Android SDK; builds run in CI.
- Parity rule: existing 39 unit + 18 UI tests must pass unchanged after every
  phase — that is the exact-same-working proof.

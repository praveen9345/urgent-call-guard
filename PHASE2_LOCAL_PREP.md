# Phase 0+2 Local Prep — done 2026-12-28 (no push, no build)

Local-only preparation per `CONVERSION_PLAN.md` §4 Phase 0/2 and §7.
`original_v1/` untouched (read/copy only). No GitHub push, no build attempted
(no Java/Android SDK on this VM). CI verification still required — see below.

## Layout created (`kmp/` is the new Gradle root)

```
kmp/
  settings.gradle.kts        include(":androidApp") + include(":shared")
  build.gradle.kts           + 2 plugin aliases (apply false)
  gradle/libs.versions.toml  + kotlin-multiplatform, android-kotlin-multiplatform-library, kotlin-test
  gradle/wrapper/, gradlew, gradle.properties, version.properties (29, unchanged)
  .env.example, .gitignore, metadata.json, MIGRATION_HANDOFF.md,
  PLAY_RELEASE_GUIDE.md, PRIVACY_POLICY.md, README.md (Phase 1 scaffold)
  .github/workflows/         both workflows, :app: → :androidApp:, app/build → androidApp/build
  androidApp/                original_v1/app copied verbatim (see edits below)
  shared/                    NEW empty KMP module (Phase 2 skeleton)
    build.gradle.kts
    src/commonMain/kotlin/.gitkeep
    src/commonTest/kotlin/.gitkeep
```

## Copied / added / changed

- Copied: `original_v1/app/` → `kmp/androidApp/` (all files); root build files,
  `gradle/`, workflows, docs listed above. Total `kmp/`: **124 files, 1.7 MB**.
- Excluded (remain only in frozen `original_v1/`, not build inputs):
  `.aistudio/` temp media (10 files, 444 KB), `marketing-assets/` (4 files),
  `play-store-assets/` (9 files), original root `README.md` (kmp scaffold README kept).
- Added: `kmp/shared/build.gradle.kts` — Kotlin 2.2.10 multiplatform plugin +
  AGP 9.1.1 `com.android.kotlin.multiplatform.library` plugin, `androidLibrary`
  (namespace `com.example.shared`, compileSdk 36, minSdk 26), `iosArm64()` +
  `iosSimulatorArm64()` declared (no iOS code), empty commonMain,
  commonTest depends on `kotlin-test`. Nothing moved into it yet.
- Changed (complete list, all mechanical):
  1. `settings.gradle.kts`: `include(":app")` → `include(":androidApp")` + `include(":shared")`
  2. `build.gradle.kts`: +2 plugin aliases `apply false`
  3. `gradle/libs.versions.toml`: +3 catalog entries (above); no version changes
  4. `androidApp/build.gradle.kts`: +`implementation(project(":shared"))`;
     export-task source filenames `app-debug.apk`/`app-release.apk`/`app-release.aab`
     → `androidApp-*` (module-rename consequence; tasks are `onlyIf`-guarded)
  5. Both workflows: `:app:` → `:androidApp:`, `app/build/outputs` → `androidApp/build/outputs`
  6. `version.properties`: comment only (`:app:bumpVersion` → `:androidApp:bumpVersion`);
     VERSION_CODE stays 29
- No Kotlin source, resource, manifest, signing, or dependency-version changes.

## Verification done (local, static)

- Kotlin sources: **52/52 files, SHA-256 checksums identical** between
  `original_v1/app` and `kmp/androidApp` (47 main + 5 test).
- `diff -rq original_v1/app kmp/androidApp`: only `build.gradle.kts` differs (edits above).
- Root-file diffs reviewed line-by-line: only the 6 mechanical changes above.
- Test inventory: `src/test` = **59 `@Test`** (EscalationEngine 39 + UI 18 +
  2 template) — these are what CI `testDebugUnitTest` runs. The 60th test is
  instrumented (`androidTest`, 1) and is **not** run by the existing workflows;
  plan's "60/60" gate should read 59/59 in CI.

## Flagged gaps — what the build files actually require (no fixes made, per plan)

1. **`debug.keystore` absent** (gitignored, not in zip): `androidApp/build.gradle.kts`
   `signingConfigs.debugConfig` points at `${rootDir}/debug.keystore` and the
   `debug` build type uses it. CI workflows run `testDebugUnitTest` (no APK
   packaging/signing) + signed release bundle/APK via `release` config from
   GitHub Secrets env vars — so CI is *expected* unaffected. `assembleDebug`
   would fail without the file. Unverified until CI: whether AGP validates the
   signing config during the test task. If CI fails on this, options then:
   generate a standard debug keystore in a workflow step, or drop the
   `debugConfig` assignment — not changed now (signing configs are invariant §2.3).
2. **google-services / secrets plugins without `google-services.json`/`.env`**:
   already mitigated in the shipped files — `googleServices { missingGoogleServicesStrategy = WARN }`
   in `androidApp/build.gradle.kts` plus `googleServices.missing.passthrough=true`
   in `gradle.properties`; all Firebase dependencies are commented out. Secrets
   plugin: `.env` absent but `defaultPropertiesFileName = ".env.example"` present
   (its only key is commented out). Expected: warnings only, no failure. No fix needed.

## Unverified until CI (Phase 0+2 gate)

- Gradle configuration succeeds with AGP 9.1.1 + Kotlin 2.2.10 multiplatform +
  `com.android.kotlin.multiplatform.library` `androidLibrary` DSL (chosen as the
  current standard for AGP 9; classic `com.android.library` + `androidTarget`
  is the fallback if it clashes — plan §6 risk).
- iOS targets declared on ubuntu CI: expected "disabled on this machine" warning, not error.
- 59/59 unit tests green; signed AAB builds; export task fires
  (`UrgentCall-v1.0.29-release.aab` artifact present — depends on AGP output
  filename actually becoming `androidApp-release.aab`).
- Shared AAR (empty) does not change APK/AAB behavior or permission list.
- The two gaps above behave as expected.

## Exact next steps (GitHub push — requires user approval first)

1. Clone `praveen9345/urgent-call-guard`, branch from `main`:
   `git checkout -b kmp/phase2-skeleton`
2. Make `kmp/` contents the branch root (workflows/settings must be at repo root
   to run): copy `kmp/*` and `kmp/.github`, `kmp/.env.example`, `kmp/.gitignore`
   over the repo root; `git rm -r app` (replaced by `androidApp/`).
   Keep existing root asset dirs (`marketing-assets/`, `play-store-assets/`)
   if present in repo — they were excluded from the local copy, not deleted.
   Also copy `CONVERSION_PLAN.md` + this file into branch root (kmp README links to them).
3. `git status` / review diff: expect `app/` → `androidApp/` renames, new
   `shared/`, and only the 6 mechanical edits above. No keystore/secret files
   (`.gitignore` already covers `*.jks`, `debug.keystore`, `.env`).
4. Commit (e.g. `KMP Phase 0+2: androidApp copy + empty shared module`),
   push the branch. `main` stays untouched = shipped v1.0.29 source.
5. GitHub → Actions → "Build Play Store Release AAB" → Run workflow on
   `kmp/phase2-skeleton` (existing signing secrets apply; no new secrets needed).
6. Gate check: `testDebugUnitTest` 59/59 green + signed AAB artifact uploaded.
   If red, fix on the branch only (plugin fallback / debug.keystore step),
   never by editing `original_v1/` or `main`.
7. Only after green: Phase 3 (move `model/` + classifier/deduplicator into
   `shared/commonMain`), same parity gate.

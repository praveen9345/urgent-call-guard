# Urgent Call — Google AI Studio Migration & Continuity Guide

Use this document when moving **Urgent Call** to another Google AI Studio account (or continuing development on a new GitHub clone).

---

## 1. Critical Invariants (DO NOT CHANGE in the New Account)

Any future assistant or developer continuing this project **must preserve** these values so Google Play Store updates continue working seamlessly:

- **Application ID:** `com.aistudio.urgentcallguard.k7m2px` (`app/build.gradle.kts`) — **NEVER change** once published or uploaded to Google Play Console.
- **Namespace:** `com.example` (matches the directory layout under `app/src/main/java/com/example/`).
- **App Name:** `Urgent Call` (`res/values/strings.xml`, `settings.gradle.kts`, `metadata.json`).
- **Minimum Version Code:** `version.properties` is currently `1.0.29` (`VERSION_CODE=29`). Always **increment** (`gradle :app:bumpVersion`) for new Play Console releases; never reset to a lower number.
- **Signing Configs:** Keep `signingConfigs` (`release` and `debugConfig`), `debug.keystore.base64`, and `.github/workflows/*.yml` untouched. Private `my-upload-key.jks` stays **outside** the repo (on local PC + GitHub Actions Secrets).
- **Privacy & Play Policy Architecture:**
  - **100% offline:** Zero `INTERNET` permission, zero analytics/ads, zero `READ_CALL_LOG` / `READ_PHONE_STATE` / `READ_CONTACTS`.
  - **26 Languages Supported:** All `app/src/main/res/values*/strings.xml` translations (including Nepali `values-ne`) are complete—update all locale `strings.xml` files whenever adding new UI text.
  - Keep `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` in `metadata.json`.

---

## 2. How to Migrate to Your New Google AI Studio Account

### Option 1 — Import from GitHub (Recommended)
Because your code, `.github/workflows/`, `PRIVACY_POLICY.md`, `play-store-assets/`, and `marketing-assets/` live cleanly in GitHub (`praveen9345/urgent-call-guard`):
1. Ensure your latest changes (including `.github/workflows/build-release-apk.yml`, `play-store-assets/`, `marketing-assets/`, and this `MIGRATION_HANDOFF.md`) are committed and pushed to your GitHub repo.
   *(If moving to a different GitHub account too, either transfer/fork the repo or push the local folder to the new GitHub repo.)*
2. Sign in to your **new Google AI Studio account**.
3. Open **Apps / Build → Import from GitHub** and select your repository.
4. On your first prompt in the new AI Studio chat, tell the assistant:
   > *"Read `MIGRATION_HANDOFF.md` before making any changes so you preserve our Play Store `applicationId`, version code (`29+`), signing config, and 26-language offline architecture."*

### Option 2 — Remix / Export ZIP
1. In the **current AI Studio account**, click the **Shared App URL** in a browser tab signed into your **new Google AI Studio account** and choose **Copy / Remix app** *(or use **Settings → Download project as ZIP** and upload/push to GitHub for the new account)*.
2. After importing into the new account, verify `app/build.gradle.kts` still has `applicationId = "com.aistudio.urgentcallguard.k7m2px"` and `version.properties` still has `VERSION_CODE=29` (or higher).
   *(AI Studio sometimes generates a fresh random `applicationId` on brand-new templates—do not let it overwrite yours!)*

---

## 3. Repository Map & Included Assets

- **`app/`**: Kotlin + Jetpack Compose + Material 3 + Room + DataStore source code, unit & Robolectric UI tests (`app/src/test/java/com/example/`), R8 release rules (`app/proguard-rules.pro`), and 26-language string resources.
- **`.github/workflows/build-release-aab.yml`**: Cloud workflow to run tests and build signed Play Store `UrgentCall-v*-release.aab` + R8 `mapping.txt`.
- **`.github/workflows/build-release-apk.yml`**: Cloud workflow to run tests and build signed testing `UrgentCall-v*-release.apk`.
- **`play-store-assets/`**: Exact-dimension Google Play Console PNGs (`512×512` icon, `1024×500` feature graphic, `1080×1920` phone screenshots, `1920×1080` tablet screenshots).
- **`marketing-assets/`**: Social media branding (`1024×1024` circular-safe logo, `1640×624` Facebook cover banner, `1080×1080` info card, and `PAGE_INFO_AND_COPY.md`).
- **`PRIVACY_POLICY.md` & `PLAY_RELEASE_GUIDE.md`**: Hosted Play Console privacy policy and full release instructions.

---

## 4. What Stays Outside This Project (Keep Safe!)

1. **`my-upload-key.jks` + Store/Key Passwords** — Never stored in the project; kept safely on your PC and in GitHub Repo Secrets (`ANDROID_KEYSTORE_BASE64`, `KEYSTORE_STORE_PASSWORD`, `KEYSTORE_KEY_PASSWORD`).
2. **Google Play Console Account Access** — Production releases remain tied to your Google Play Developer account regardless of which AI Studio account edits the code.

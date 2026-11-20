# Urgent Call — Method B Release Build, GitHub & Google Play Guide

## Why Google Play Solves Android 12+ Install Blocks

Sharing a `-debug.apk` directly over WhatsApp or Telegram triggers two protections on friends' phones:

1. **Google Play Protect Fraud Protection:** Play Protect automatically blocks sideloaded APKs received via messaging apps whenever the app declares `BIND_NOTIFICATION_LISTENER_SERVICE` (Notification Access) — showing *"App blocked to protect your device"* even on Android 12.
2. **Android 13+ Restricted Settings:** Sideloaded APKs also disable Notification Access until manually unlocked in App Info.

**Long-term solution:** Build a signed **Release App Bundle (`.aab`)** on your own computer (**Method B**) and share it through **Google Play Internal Testing** (free for up to 100 testers, zero Play Protect blocks, ~70% smaller R8-shrunk download, automatic updates).

---

## Part 1 — Method B: Build & Sign `.aab` on Your Own Computer

### Prerequisites on Your Computer

- **JDK 17** (or Android Studio's bundled JetBrains Runtime)
- **Android Studio** (recommended — opens the project and downloads SDK 36 & Gradle 9.3.1 automatically)
  *OR* standalone **Android SDK (API 36)** + **Gradle 9.3.1** on your `PATH`.

> **Gradle Wrapper Tip:** This clean repository includes `gradle/wrapper/gradle-wrapper.properties` (`gradle-9.3.1-bin.zip`). Opening the folder in Android Studio handles Gradle automatically. If you prefer running `./gradlew` from terminal, run `gradle wrapper` once on your machine to generate `gradlew` and `gradlew.bat`.

---

### Step 1 — Create Your Private Upload Keystore (One-Time Setup)

Run this in your terminal (macOS/Linux or Windows PowerShell/CMD with JDK installed). Keep `my-upload-key.jks` backed up safely — **never commit it to GitHub** (`.gitignore` already excludes `*.jks`).

```bash
keytool -genkey -v \
  -keystore my-upload-key.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias upload
```

*(On Windows PowerShell, put it on one line or replace `\` with `` ` ``.)*

---

### Step 2 — Build the Signed Release App Bundle (`.aab`)

#### Option A: Terminal on macOS / Linux

```bash
export KEYSTORE_PATH="/absolute/path/to/my-upload-key.jks"
export STORE_PASSWORD="your_store_password"
export KEY_PASSWORD="your_key_password"

# Optional: increment VERSION_CODE in version.properties before a new Play release
gradle :app:bumpVersion

# Build R8-shrunk, signed Release App Bundle (.aab)
gradle :app:bundleRelease
```

#### Option B: Terminal on Windows (PowerShell)

```powershell
$env:KEYSTORE_PATH = "C:\path\to\my-upload-key.jks"
$env:STORE_PASSWORD = "your_store_password"
$env:KEY_PASSWORD = "your_key_password"

# Optional: increment VERSION_CODE in version.properties before a new Play release
gradle :app:bumpVersion

# Build R8-shrunk, signed Release App Bundle (.aab)
gradle :app:bundleRelease
```

#### Option C: Android Studio GUI (No Terminal Needed)

1. Open the project in Android Studio and wait for Gradle sync.
2. Click **Build → Generate Signed App Bundle / APK**.
3. Choose **Android App Bundle** → **Next**.
4. Select your `my-upload-key.jks`, enter keystore password, alias `upload`, and key password → **Next**.
5. Choose **`release`** build variant → **Create**.

#### Output Location

Your Play-ready bundle is created at:
- `UrgentCall-v<versionName>-release.aab` (project root, via Gradle `bundleRelease`)
- `app/build/outputs/bundle/release/app-release.aab`

*(If you also ever want a signed Release APK for direct testing: `gradle :app:assembleRelease`.)*

---

### Optional: Running Debug Builds on Your Computer

`debug.keystore` is excluded from Git by `.gitignore`, while `debug.keystore.base64` is included in the repository. To run `gradle :app:assembleDebug` locally, decode it once:

- **macOS / Linux:**
  ```bash
  base64 -d debug.keystore.base64 > debug.keystore
  ```
- **Windows PowerShell:**
  ```powershell
  [IO.File]::WriteAllBytes("debug.keystore", [Convert]::FromBase64String((Get-Content -Raw debug.keystore.base64)))
  ```

---

## Part 2 — Clean Git & GitHub Upload

This repository's `.gitignore` already excludes `**/build/`, `.gradle/`, `.idea/`, `*.apk`, `*.aab`, `*.jks`, `*.keystore`, `debug.keystore`, `.env`, `local.properties`, `.build-outputs/`, and `public/`.

1. Initialize and verify only source files and docs are staged (no `.jks`, `.apk`, `.aab`, or `.env`):
   ```bash
   git init
   git status
   ```
2. Commit and push to your GitHub repository:
   ```bash
   git add .
   git commit -m "Urgent Call v1.0.29 - Play-ready offline Android app"
   git branch -M main
   git remote add origin https://github.com/<your-username>/<your-repo>.git
   git push -u origin main
   ```
3. Once pushed, you can link directly to `https://github.com/<your-username>/<your-repo>/blob/main/PRIVACY_POLICY.md` as your **Privacy Policy URL** in Google Play Console.

### Automated Cloud Build with GitHub Actions (`.github/workflows/build-release-aab.yml`)

You can also let GitHub build and sign `UrgentCall-v<versionName>-release.aab` automatically in the cloud:

1. Generate `my-upload-key.jks` with `-alias upload` and encode it to base64:
   - macOS/Linux: `base64 -w 0 my-upload-key.jks` (or `base64 -i my-upload-key.jks | tr -d '\n'` on macOS)
   - Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("my-upload-key.jks")) | Set-Clipboard`
2. On GitHub, go to **Settings → Secrets and variables → Actions → New repository secret** and add:
   - `ANDROID_KEYSTORE_BASE64`
   - `KEYSTORE_STORE_PASSWORD`
   - `KEYSTORE_KEY_PASSWORD`
3. Go to the **Actions** tab → **Build Play Store Release AAB** → **Run workflow** (or push a tag like `v1.0.29`).
4. Download the **`urgent-call-release-aab`** artifact zip containing your signed `.aab` and R8 `mapping.txt`.

---

## Part 3 — Publish via Google Play Internal Testing (Fastest for Friends)

Google Play **Internal Testing** lets up to **100 testers** install immediately without waiting for full public review:

1. Open [Google Play Console](https://play.google.com/console) → **Create app** (**App name:** `Urgent Call`).
2. Under **App integrity → Play App Signing**, let Google Play manage app signing (your `my-upload-key.jks` acts as your Upload Key).
3. Go to **Testing → Internal testing → Create new release**.
4. Upload `UrgentCall-v<versionName>-release.aab`, add release notes, and roll out to Internal Testing.
5. Under **Testers**, create an email list with your friends' Google Play Gmail addresses, copy the **Opt-in URL**, and send it on WhatsApp/Telegram.
6. Your friends tap the link → **Accept invite** → **Download on Google Play**.

---

## Part 4 — Play Console App Content & Data Safety Checklist

When preparing for Closed Testing or Production:

- **Privacy Policy URL:** Link to your hosted `PRIVACY_POLICY.md`.
- **Data Safety:** Declare **No data collected** and **No data shared** (all missed-call checks and Room history stay 100% offline on-device; zero `INTERNET` permission).
- **Special Permissions Declaration:** Explain concisely that `BIND_NOTIFICATION_LISTENER_SERVICE` runs strictly on-device to detect repeated missed-call notifications from the user's selected dialer/WhatsApp so `ACCESS_NOTIFICATION_POLICY` can temporarily unmute Silent/Vibrate mode during urgent repeated calls.
- **Permissions Intentionally Omitted:** `INTERNET`, `READ_CALL_LOG`, `READ_PHONE_STATE`, `READ_CONTACTS`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, and `ACCESS_FINE_LOCATION`.

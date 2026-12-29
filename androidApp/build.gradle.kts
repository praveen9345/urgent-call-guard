import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.File
import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

val versionPropsFile = rootProject.layout.projectDirectory.file("version.properties")
val versionPropsText =
  providers.fileContents(versionPropsFile).asText.orElse(
    "VERSION_MAJOR=1\nVERSION_MINOR=0\nVERSION_PATCH=0\nVERSION_CODE=2\n"
  )
val versionProps =
  Properties().apply {
    versionPropsText.get().reader().use { load(it) }
  }
val appVersionMajor = versionProps.getProperty("VERSION_MAJOR", "1").trim().toIntOrNull() ?: 1
val appVersionMinor = versionProps.getProperty("VERSION_MINOR", "0").trim().toIntOrNull() ?: 0
val appVersionPatch = versionProps.getProperty("VERSION_PATCH", "0").trim().toIntOrNull() ?: 0
val appVersionCode = versionProps.getProperty("VERSION_CODE", "2").trim().toIntOrNull() ?: 2
val appVersionName = "$appVersionMajor.$appVersionMinor.$appVersionPatch"

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.urgentcallguard.k7m2px"
    minSdk = 26
    targetSdk = 36
    versionCode = appVersionCode
    versionName = appVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      // Robolectric downloads android-all runtime jars itself, bypassing
      // Gradle repositories (default repo1.maven.org -> CI 429s). Point
      // its fetcher at Google's Maven Central mirror too.
      all {
        it.systemProperty(
          "robolectric.dependency.repo.url",
          "https://maven-central.storage-download.googleapis.com/maven2"
        )
        it.systemProperty("robolectric.dependency.repo.id", "google-maven-central-mirror")
      }
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(project(":shared"))
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // implementation(libs.firebase.firestore)
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

abstract class ExportVersionedApkTask : DefaultTask() {
  @get:InputFile abstract val sourceApk: RegularFileProperty

  @get:OutputFile abstract val exportedApk: RegularFileProperty

  @get:Internal abstract val rootOutputDir: DirectoryProperty

  @TaskAction
  fun exportLatestApk() {
    val apk = sourceApk.get().asFile
    val destination = exportedApk.get().asFile
    val outDir = rootOutputDir.get().asFile

    // Always keep only the single latest versioned APK in the root folder.
    outDir.listFiles()?.forEach { existing ->
      if (
        existing.isFile &&
          existing.name != destination.name &&
          existing.name.endsWith(".apk", ignoreCase = true)
      ) {
        existing.delete()
      }
    }

    apk.copyTo(destination, overwrite = true)
    logger.lifecycle("Exported latest versioned APK to ${destination.absolutePath}")
  }
}

val rootDirRef = rootProject.layout.projectDirectory
val exportVersionedDebugApk =
  tasks.register<ExportVersionedApkTask>("exportVersionedDebugApk") {
    description = "Copies only the latest debug APK with its version number to the project root."
    sourceApk.set(layout.buildDirectory.file("outputs/apk/debug/androidApp-debug.apk"))
    exportedApk.set(rootDirRef.file("UrgentCall-v$appVersionName-debug.apk"))
    rootOutputDir.set(rootDirRef)
    onlyIf { sourceApk.get().asFile.exists() }
  }

val exportVersionedReleaseApk =
  tasks.register<ExportVersionedApkTask>("exportVersionedReleaseApk") {
    description = "Copies only the latest release APK with its version number to the project root."
    sourceApk.set(layout.buildDirectory.file("outputs/apk/release/androidApp-release.apk"))
    exportedApk.set(rootDirRef.file("UrgentCall-v$appVersionName-release.apk"))
    rootOutputDir.set(rootDirRef)
    onlyIf { sourceApk.get().asFile.exists() }
  }

tasks.register("bumpVersion") {
  description = "Manually increments VERSION_CODE in version.properties for the next build."
  val propsFile = versionPropsFile.asFile
  val major = appVersionMajor
  val minor = appVersionMinor
  val patch = appVersionPatch
  val nextCode = appVersionCode + 1
  doLast {
    propsFile.writeText(
      buildString {
        appendLine("# App version metadata (run `gradle :app:bumpVersion` when preparing a new release; never auto-bumped on refresh)")
        appendLine("VERSION_MAJOR=$major")
        appendLine("VERSION_MINOR=$minor")
        appendLine("VERSION_PATCH=$patch")
        appendLine("VERSION_CODE=$nextCode")
      }
    )
    logger.lifecycle("Updated version.properties to VERSION_CODE=$nextCode ($major.$minor.$patch)")
  }
}

val exportVersionedReleaseBundle =
  tasks.register<ExportVersionedApkTask>("exportVersionedReleaseBundle") {
    description = "Copies only the latest release App Bundle (.aab) with its version number to the project root."
    sourceApk.set(layout.buildDirectory.file("outputs/bundle/release/androidApp-release.aab"))
    exportedApk.set(rootDirRef.file("UrgentCall-v$appVersionName-release.aab"))
    rootOutputDir.set(rootDirRef)
    onlyIf { sourceApk.get().asFile.exists() }
  }

tasks.matching { it.name == "assembleDebug" }.configureEach {
  finalizedBy(exportVersionedDebugApk)
}

tasks.matching { it.name == "assembleRelease" }.configureEach {
  finalizedBy(exportVersionedReleaseApk)
}

tasks.matching { it.name == "bundleRelease" }.configureEach {
  finalizedBy(exportVersionedReleaseBundle)
}

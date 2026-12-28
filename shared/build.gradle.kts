// Phase 2 KMP skeleton: empty shared module, no code moved yet.
// Pure domain/model code moves into commonMain in Phase 3/4 (see ../CONVERSION_PLAN.md).
plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
  androidLibrary {
    namespace = "com.example.shared"
    compileSdk = 36
    minSdk = 26
  }

  // Declared now, no iOS code yet (Phase 6, only on user go).
  // On non-macOS CI these targets are disabled with a warning, not an error.
  iosArm64()
  iosSimulatorArm64()

  sourceSets {
    commonMain.dependencies {
      // Intentionally empty in Phase 2.
    }
    commonTest.dependencies {
      implementation(libs.kotlin.test)
    }
  }
}

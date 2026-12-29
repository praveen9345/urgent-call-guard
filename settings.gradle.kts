pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    // Google mirror of Maven Central FIRST: repo.maven.apache.org
    // 429s repeatedly in CI (runs 52504739675/52506235264); mirror
    // serves same artifacts, mavenCentral() stays as fallback.
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    // Google mirror of Maven Central FIRST: repo.maven.apache.org
    // 429s repeatedly in CI (runs 52504739675/52506235264); mirror
    // serves same artifacts, mavenCentral() stays as fallback.
    maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
    mavenCentral()
  }
}

rootProject.name = "Urgent Call"

include(":androidApp")
include(":shared")

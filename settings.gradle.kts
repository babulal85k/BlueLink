pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("androidx.*")
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google {
      content {
        includeGroupByRegex("androidx.*")
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
      }
    }
    mavenCentral()
  }
}

plugins {
  id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "BlueLink"

// Shared reusable offline core modules (strictly zero Firebase dependencies)
include(":core:common")
include(":core:security")
include(":core:protocol")
include(":core:bluetooth")
include(":core:calling")
include(":core:maps")
include(":core")
include(":core:ui")

// Independently distributable applications
include(":app")   // BlueLink Free (com.bluelink.voice — 100% offline)
include(":pro")   // BlueLink Pro  (com.bluelink.voice.pro — offline + online Global Track)
include(":wear")  // BlueLink Wear OS

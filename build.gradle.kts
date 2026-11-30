// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.compose.compiler) apply false
  alias(libs.plugins.kotlin.serialization) apply false
}

tasks.register("assembleDebug") {
  description = "Assembles debug build for the application"
  group = "build"
  dependsOn(":app:assembleDebug")
}

tasks.register("assembleRelease") {
  description = "Assembles release build for the application"
  group = "build"
  dependsOn(":app:assembleRelease")
}

tasks.register("assemble") {
  description = "Assembles all builds for the application"
  group = "build"
  dependsOn(":app:assemble")
}

tasks.register("bundleRelease") {
  description = "Bundles release Android App Bundle (AAB) for Play Store"
  group = "build"
  dependsOn(":app:bundleRelease")
}

tasks.register("bundle") {
  description = "Bundles all AAB artifacts for the application"
  group = "build"
  dependsOn(":app:bundle")
}

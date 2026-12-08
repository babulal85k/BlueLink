// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.library) apply false
  alias(libs.plugins.compose.compiler) apply false
  alias(libs.plugins.kotlin.serialization) apply false
}

tasks.register("assembleDebug") {
  description = "Assembles debug builds for mobile and Wear OS"
  group = "build"
  dependsOn(":app:assembleDebug", ":wear:assembleDebug")
}

tasks.register("assembleRelease") {
  description = "Assembles release builds for mobile and Wear OS"
  group = "build"
  dependsOn(":app:assembleRelease", ":wear:assembleRelease")
}

tasks.register("assemble") {
  description = "Assembles all builds for mobile and Wear OS"
  group = "build"
  dependsOn(":app:assemble", ":wear:assemble")
}

tasks.register("bundleRelease") {
  description = "Bundles release Android App Bundles (AAB) for Play Store"
  group = "build"
  dependsOn(":app:bundleRelease", ":wear:bundleRelease")
}

tasks.register("bundle") {
  description = "Bundles all AAB artifacts for mobile and Wear OS"
  group = "build"
  dependsOn(":app:bundle", ":wear:bundle")
}

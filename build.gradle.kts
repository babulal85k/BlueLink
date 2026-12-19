// Top-level build file for BlueLink multi-module monorepo.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.library) apply false
  alias(libs.plugins.compose.compiler) apply false
  alias(libs.plugins.kotlin.serialization) apply false
  alias(libs.plugins.google.services) apply false
}

tasks.register("assembleDebug") {
  description = "Assembles debug builds for BlueLink Free, BlueLink Pro, and Wear OS"
  group = "build"
  dependsOn(":app:assembleDebug", ":pro:assembleDebug", ":wear:assembleDebug")
}

tasks.register("assembleRelease") {
  description = "Assembles release builds for BlueLink Free, BlueLink Pro, and Wear OS"
  group = "build"
  dependsOn(":app:assembleRelease", ":pro:assembleRelease", ":wear:assembleRelease")
}

tasks.register("assemble") {
  description = "Assembles all builds for BlueLink Free, BlueLink Pro, and Wear OS"
  group = "build"
  dependsOn(":app:assemble", ":pro:assemble", ":wear:assemble")
}

tasks.register("bundleRelease") {
  description = "Bundles independent release AABs for BlueLink Free, BlueLink Pro, and Wear OS"
  group = "build"
  dependsOn(":app:bundleRelease", ":pro:bundleRelease", ":wear:bundleRelease")
}

tasks.register("bundle") {
  description = "Bundles all AAB artifacts for BlueLink Free, BlueLink Pro, and Wear OS"
  group = "build"
  dependsOn(":app:bundle", ":pro:bundle", ":wear:bundle")
}

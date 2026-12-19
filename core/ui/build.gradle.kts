plugins {
  alias(libs.plugins.android.library)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

android {
  namespace = "com.bluelink.voice.core.ui"
  compileSdk = 37

  defaultConfig {
    minSdk = 29
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  api(project(":core"))

  val composeBom = platform(libs.androidx.compose.bom)
  api(composeBom)

  api(libs.androidx.core.ktx)
  api(libs.androidx.lifecycle.runtime.ktx)
  api(libs.androidx.activity.compose)
  api(libs.androidx.lifecycle.runtime.compose)
  api(libs.androidx.lifecycle.viewmodel.compose)

  api(libs.androidx.compose.ui)
  api(libs.androidx.compose.ui.tooling.preview)
  api(libs.androidx.compose.material3)
  api(libs.androidx.compose.material.icons.extended)
  debugImplementation(libs.androidx.compose.ui.tooling)

  api(libs.kotlinx.coroutines.android)
  api(libs.androidx.navigation3.ui)
  api(libs.androidx.navigation3.runtime)
  api(libs.androidx.lifecycle.viewmodel.navigation3)

  // Offline Street Map (MapLibre Native OpenGL ES)
  api(libs.maplibre.android.opengl)

  // CameraX for optimized offline photo & video capture
  api(libs.androidx.camera.core)
  api(libs.androidx.camera.camera2)
  api(libs.androidx.camera.lifecycle)
  api(libs.androidx.camera.video)
  api(libs.androidx.camera.view)
  api(libs.androidx.camera.compose)

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
}

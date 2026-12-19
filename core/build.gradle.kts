plugins {
  alias(libs.plugins.android.library)
}

android {
  namespace = "com.bluelink.voice.core"
  compileSdk = 37

  defaultConfig {
    minSdk = 29
    consumerProguardFiles("consumer-rules.pro")
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  api(project(":core:common"))
  api(project(":core:security"))
  api(project(":core:protocol"))
  api(project(":core:bluetooth"))
  api(project(":core:calling"))
  api(project(":core:maps"))

  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.ktx)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.concentus)

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
}

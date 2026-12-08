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
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.ktx)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.concentus)

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
}

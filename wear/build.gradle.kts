import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

fun loadSigningProps(fileName: String): Properties {
  val f = rootProject.file(fileName)
  return Properties().apply {
    if (f.exists()) f.inputStream().use(::load)
  }
}

val freeSigningProps = loadSigningProps("keystore.properties")
val freeStorePath = freeSigningProps.getProperty("storeFile")?.trim().orEmpty()
val freeStorePassword = freeSigningProps.getProperty("storePassword")?.trim().orEmpty()
val freeKeyAlias = freeSigningProps.getProperty("keyAlias")?.trim().orEmpty()
val freeKeyPassword = freeSigningProps.getProperty("keyPassword")?.trim().orEmpty()
val hasFreeReleaseSigning = freeStorePath.isNotEmpty() &&
  file(freeStorePath).exists() &&
  freeStorePassword.isNotEmpty() &&
  freeKeyAlias.isNotEmpty() &&
  freeKeyPassword.isNotEmpty()

val proSigningProps = loadSigningProps("keystore.pro.properties")
val proStorePath = proSigningProps.getProperty("storeFile")?.trim().orEmpty()
val proStorePassword = proSigningProps.getProperty("storePassword")?.trim().orEmpty()
val proKeyAlias = proSigningProps.getProperty("keyAlias")?.trim().orEmpty()
val proKeyPassword = proSigningProps.getProperty("keyPassword")?.trim().orEmpty()
val hasProReleaseSigning = proStorePath.isNotEmpty() &&
  file(proStorePath).exists() &&
  proStorePassword.isNotEmpty() &&
  proKeyAlias.isNotEmpty() &&
  proKeyPassword.isNotEmpty()

android {
  namespace = "com.bluelink.voice.wear"
  compileSdk = 37

  defaultConfig {
    applicationId = "com.bluelink.voice"
    minSdk = 29
    targetSdk = 37
    versionCode = 1007
    versionName = "3.0-wear"
  }

  signingConfigs {
    create("freeRelease") {
      if (hasFreeReleaseSigning) {
        storeFile = file(freeStorePath)
        storePassword = freeStorePassword
        keyAlias = freeKeyAlias
        keyPassword = freeKeyPassword
      }
    }
    create("proRelease") {
      if (hasProReleaseSigning) {
        storeFile = file(proStorePath)
        storePassword = proStorePassword
        keyAlias = proKeyAlias
        keyPassword = proKeyPassword
      }
    }
  }

  flavorDimensions += "tier"
  productFlavors {
    create("free") {
      dimension = "tier"
      applicationId = "com.bluelink.voice"
      versionCode = 1007
      versionName = "3.0-wear"
      buildConfigField("boolean", "IS_PRO_EDITION", "false")
      buildConfigField("String", "EDITION_NAME", "\"BlueLink\"")
      if (hasFreeReleaseSigning) {
        signingConfig = signingConfigs.getByName("freeRelease")
      }
    }
    create("pro") {
      dimension = "tier"
      applicationId = "com.bluelink.voice.pro"
      versionCode = 1001
      versionName = "1.0.0-pro-wear"
      buildConfigField("boolean", "IS_PRO_EDITION", "true")
      buildConfigField("String", "EDITION_NAME", "\"BlueLink Pro\"")
      if (hasProReleaseSigning) {
        signingConfig = signingConfigs.getByName("proRelease")
      }
    }
  }

  buildTypes {
    debug {
      signingConfig = signingConfigs.getByName("debug")
    }
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    aidl = false
    buildConfig = true
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  implementation(project(":core"))

  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android & Lifecycle
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.activity.compose)

  // Compose UI & Icons
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.material.icons.extended)

  // Wear OS Compose Material 3 (1.7.2)
  implementation(libs.androidx.wear.compose.material3)
  implementation(libs.androidx.wear.compose.foundation)
  implementation(libs.androidx.wear.compose.navigation3)
  implementation(libs.androidx.wear.compose.ui.tooling)

  // Navigation 3
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  // Coroutines
  implementation(libs.kotlinx.coroutines.android)

  // Tooling & Testing
  debugImplementation(libs.androidx.compose.ui.tooling)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
}

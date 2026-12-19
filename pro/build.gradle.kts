import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.services)
}

val proKeystoreFile = rootProject.file("keystore.pro.properties")
val proKeystoreProps = Properties().apply {
  if (proKeystoreFile.exists()) {
    proKeystoreFile.inputStream().use(::load)
  }
}
val proStorePath = proKeystoreProps.getProperty("storeFile")?.trim().orEmpty()
val proStorePassword = proKeystoreProps.getProperty("storePassword")?.trim().orEmpty()
val proKeyAlias = proKeystoreProps.getProperty("keyAlias")?.trim().orEmpty()
val proKeyPassword = proKeystoreProps.getProperty("keyPassword")?.trim().orEmpty()
val hasProReleaseSigning = proStorePath.isNotEmpty() &&
  file(proStorePath).exists() &&
  proStorePassword.isNotEmpty() &&
  proKeyAlias.isNotEmpty() &&
  proKeyPassword.isNotEmpty()

android {
  namespace = "com.bluelink.voice.pro"
  compileSdk = 37

  defaultConfig {
    applicationId = "com.bluelink.voice.pro"
    minSdk = 29
    targetSdk = 37
    versionCode = 1
    versionName = "1.0.0-pro"
  }

  signingConfigs {
    create("release") {
      if (hasProReleaseSigning) {
        storeFile = file(proStorePath)
        storePassword = proStorePassword
        keyAlias = proKeyAlias
        keyPassword = proKeyPassword
      }
    }
  }

  buildTypes {
    release {
      if (hasProReleaseSigning) {
        signingConfig = signingConfigs.getByName("release")
      }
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
  // Shared offline core modules (zero Firebase inside core)
  implementation(project(":core:common"))
  implementation(project(":core:security"))
  implementation(project(":core:protocol"))
  implementation(project(":core:bluetooth"))
  implementation(project(":core:calling"))
  implementation(project(":core:maps"))
  implementation(project(":core"))
  implementation(project(":core:ui"))

  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // BlueLink Pro ONLY — Online Global Track Firebase, Google Sign-In & Online Map HTTP dependencies
  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.auth)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.functions)
  implementation(libs.firebase.messaging)
  implementation(libs.firebase.appcheck.playintegrity)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services.auth)
  implementation(libs.googleid)
  implementation(libs.okhttp)
  implementation(libs.kotlinx.coroutines.play.services)

  // Testing
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)
}

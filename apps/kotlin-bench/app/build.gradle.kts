plugins {
  id("com.android.application")
  id("org.jetbrains.kotlin.android")
}

android {
  namespace = "com.llamabench.kotlin"
  compileSdk = 35
  defaultConfig {
    applicationId = "com.llamabench.kotlin"
    minSdk = 29
    targetSdk = 35
    versionCode = 1
    versionName = "1.0"
  }
  buildTypes { release { isMinifyEnabled = false } }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  kotlinOptions { jvmTarget = "17" }
}

dependencies {
  implementation("androidx.core:core-ktx:1.15.0")
  implementation("androidx.activity:activity:1.9.3")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
  implementation("androidx.compose.material:material:1.7.0")
  // After `scripts/bootstrap-llama-kt.sh`: implementation(project(":llama-kt"))
}

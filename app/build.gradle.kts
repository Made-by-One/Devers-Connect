plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "studio.madebyone.devers.connect"
    compileSdk = 35
    defaultConfig {
        applicationId = "studio.madebyone.devers.connect"
        minSdk = 26
        targetSdk = 35
        versionCode = System.getenv("DEVERS_VERSION_CODE")?.toInt() ?: 1
        versionName = System.getenv("DEVERS_VERSION_NAME") ?: "1.0.2-dev"
    }
    val releaseStore = System.getenv("DEVERS_KEYSTORE_PATH")
    signingConfigs {
        if (!releaseStore.isNullOrBlank()) {
            create("production") {
                storeFile = file(releaseStore)
                storePassword = System.getenv("DEVERS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("DEVERS_KEY_ALIAS")
                keyPassword = System.getenv("DEVERS_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("debug") {
            if (!releaseStore.isNullOrBlank()) signingConfig = signingConfigs.getByName("production")
        }
        getByName("release") {
            if (!releaseStore.isNullOrBlank()) signingConfig = signingConfigs.getByName("production")
        }
    }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

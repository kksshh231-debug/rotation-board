plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CI 에서 고정 서명 키를 주면 사용하고, 없으면 기본 debug 키를 쓴다.
val fixedKeystore = System.getenv("DEBUG_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }

android {
    namespace = "io.github.rotationboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.rotationboard"
        minSdk = 26
        targetSdk = 35
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "1.0.$versionCode"
    }

    signingConfigs {
        if (fixedKeystore != null) {
            getByName("debug") { storeFile = file(fixedKeystore) }
        }
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.datastore:datastore:1.1.1")
    // 모델이 APK 에 포함되는 온디바이스 한국어 OCR
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
}

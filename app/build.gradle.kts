plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Firebase yapılandırması varsa Google girişi ve senkronizasyon açılır; yoksa uygulama yalnızca yerel çalışır.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val buildNumber = (System.getenv("BUILD_NUMBER") ?: "1").toInt()

android {
    namespace = "com.omeronur.sayfa"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.omeronur.sayfa"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    // İmza anahtarı repoda yok: yerelde app/sayfa.keystore varsa onunla, yoksa debug anahtarıyla imzalanır.
    val keystore = file("sayfa.keystore")
    if (keystore.exists()) {
        signingConfigs {
            create("sayfa") {
                storeFile = keystore
                storePassword = System.getenv("SAYFA_STORE_PASSWORD") ?: "premiapp"
                keyAlias = System.getenv("SAYFA_KEY_ALIAS") ?: "premiapp"
                keyPassword = System.getenv("SAYFA_KEY_PASSWORD") ?: "premiapp"
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (keystore.exists()) signingConfig = signingConfigs.getByName("sayfa")
        }
        getByName("release") {
            signingConfig = if (keystore.exists()) signingConfigs.getByName("sayfa") else signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    packaging {
        resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.fragment:fragment-ktx:1.8.5")

    val room = "2.6.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")

    implementation("org.jsoup:jsoup:1.18.3")

    // Google girişi, Drive erişimi, senkronizasyon
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // Taranmış PDF'de metin tanıma (cihaz üzerinde)
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
}

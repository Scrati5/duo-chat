plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.scrat.lprhud"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.scrat.lprhud"
        minSdk = 29
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        create("shared") {
            // Reuses the repo's shared key so every CI build installs over the last one.
            storeFile = file(System.getenv("LPR_KEYSTORE") ?: "../../keystore/duochat.jks")
            storePassword = System.getenv("LPR_KEYSTORE_PASSWORD") ?: "duochat"
            keyAlias = System.getenv("LPR_KEY_ALIAS") ?: "duochat"
            keyPassword = System.getenv("LPR_KEY_PASSWORD") ?: "duochat"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("shared")
        }
        debug {
            signingConfig = signingConfigs.getByName("shared")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    androidResources { noCompress += "tflite" }
    packaging {
        resources {
            excludes += listOf(
                "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*",
                "META-INF/INDEX.LIST", "META-INF/*.kotlin_module", "META-INF/native-image/**",
                "META-INF/versions/**"
            )
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    val camerax = "1.4.1"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // On-device vehicle detection (EfficientDet-Lite, COCO: car/truck/bus/motorcycle)
    implementation("com.google.mediapipe:tasks-vision:0.10.26")
    // On-device plate OCR (bundled Latin model, works offline)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // GPS
    implementation("com.google.android.gms:play-services-location:21.3.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Optional make/model/generation ID through the Claude API (user supplies a key)
    implementation("com.anthropic:anthropic-java:3.17.0")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

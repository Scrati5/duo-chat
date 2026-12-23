plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.scrat.plottwist"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.scrat.plottwist"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1)
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }

    signingConfigs {
        create("shared") {
            storeFile = file(System.getenv("DUO_KEYSTORE") ?: "../../keystore/duochat.jks")
            storePassword = System.getenv("DUO_KEYSTORE_PASSWORD") ?: "duochat"
            keyAlias = System.getenv("DUO_KEY_ALIAS") ?: "duochat"
            keyPassword = System.getenv("DUO_KEY_PASSWORD") ?: "duochat"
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
    // One file for phones, and one for the test emulator. The phone file is the one that gets published.
    splits { abi { isEnable = true; reset(); include("arm64-v8a", "x86_64"); isUniversalApk = false } }
    packaging { jniLibs { pickFirsts += setOf("lib/x86/libonnxruntime.so", "lib/armeabi-v7a/libonnxruntime.so") } }   // only in the 32-bit parts, which are not shipped
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

/** The voice engine is only published on GitHub. This build has its runtime inside, so that it cannot clash with the one that the mouth engine loads. */
val voiceEngine = layout.projectDirectory.file("libs/sherpa-onnx-static.aar").asFile
if (!voiceEngine.exists()) {
    voiceEngine.parentFile.mkdirs()
    uri("https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-static-link-onnxruntime-2.0.3.aar").toURL().openStream().use { i -> voiceEngine.outputStream().use { i.copyTo(it) } }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation(files("libs/sherpa-onnx-static.aar"))
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.28.0")
    implementation("com.google.mlkit:genai-prompt:1.0.0")
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.16.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

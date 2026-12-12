import groovy.json.JsonSlurper

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Optional: bake a Firebase config into the APK. Reads app/google-services.json (any Android client in it,
// so the Duo project's file works as-is). Without it the app asks for a setup code on first launch.
var fbApiKey = ""
var fbAppId = ""
var fbProjectId = ""
var fbWebClientId = ""
val gs = file("google-services.json")
if (gs.exists()) {
    @Suppress("UNCHECKED_CAST")
    val j = JsonSlurper().parseText(gs.readText()) as Map<String, Any?>
    fbProjectId = ((j["project_info"] as Map<String, Any?>)["project_id"] as String)
    val clients = j["client"] as List<Map<String, Any?>>
    val chosen = clients.firstOrNull {
        val ci = it["client_info"] as Map<String, Any?>
        ((ci["android_client_info"] as Map<String, Any?>?)?.get("package_name")) == "com.scrat.partnersincrime"
    } ?: clients.first()
    fbAppId = ((chosen["client_info"] as Map<String, Any?>)["mobilesdk_app_id"] as String)
    fbApiKey = (((chosen["api_key"] as List<Map<String, Any?>>).first())["current_key"] as String)
    // Web OAuth client (type 3) is what Google Sign-In needs; it appears once the Google provider is enabled.
    fbWebClientId = clients.flatMap { (it["oauth_client"] as List<Map<String, Any?>>?) ?: emptyList() }
        .firstOrNull { (it["client_type"] as Number?)?.toInt() == 3 }?.get("client_id") as String? ?: ""
    println("Firebase config baked in for project $fbProjectId")
}

android {
    namespace = "com.scrat.partnersincrime"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.scrat.partnersincrime"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1)
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
        buildConfigField("String", "FB_API_KEY", "\"$fbApiKey\"")
        buildConfigField("String", "FB_APP_ID", "\"$fbAppId\"")
        buildConfigField("String", "FB_PROJECT_ID", "\"$fbProjectId\"")
        buildConfigField("String", "FB_WEB_CLIENT_ID", "\"$fbWebClientId\"")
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
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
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
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("com.google.android.gms:play-services-location:21.3.0")

    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    testImplementation("junit:junit:4.13.2")
}

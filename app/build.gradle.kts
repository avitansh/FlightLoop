import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.reader()?.use { load(it) }
}

// Optional AirLabs key baked in at build time: AIRLABS_API_KEY in local.properties, else the environment.
val airLabsKey: String = (localProperties.getProperty("AIRLABS_API_KEY") ?: System.getenv("AIRLABS_API_KEY") ?: "")
    .trim().filter { it.isLetterOrDigit() || it == '-' || it == '_' }

// The release build is signed only when its key and password are on this machine; neither belongs in the repo.
val releaseStoreFile = rootProject.file(localProperties.getProperty("RELEASE_STORE_FILE") ?: "flightloop-release.jks")
val releaseStorePassword: String? = localProperties.getProperty("RELEASE_STORE_PASSWORD")?.trim()?.takeIf { it.isNotEmpty() }

android {
    namespace = "io.github.vijaykumar1e.flightloop"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.vijaykumar1e.flightloop"
        minSdk = 26
        targetSdk = 36
        versionCode = 11
        versionName = "0.4.1"
        buildConfigField("String", "AIRLABS_API_KEY", "\"$airLabsKey\"")
    }

    signingConfigs {
        if (releaseStorePassword != null && releaseStoreFile.exists()) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = "flightloop"
                keyPassword = releaseStorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}

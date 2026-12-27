import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Signaturschlüssel: liegt außerhalb des Projekts, Pfad mit -PsigningFile=… angeben
val signing = Properties().apply {
    providers.gradleProperty("signingFile").orNull?.let { file(it).inputStream().use(::load) }
}

android {
    namespace = "io.github.dertechnikerhd.colorsourceremote"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.dertechnikerhd.colorsourceremote"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "0.3.3"
    }
    signingConfigs {
        if (!signing.isEmpty) create("release") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("storePassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Ohne eigenen Schlüssel mit dem Testschlüssel, das reicht zum direkten Installieren
            signingConfig = signingConfigs.getByName(if (signing.isEmpty) "debug" else "release")
        }
    }
    buildFeatures { compose = true }
    // Deutsch und Englisch, ab Android 13 auch einzeln für die App wählbar
    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "de")
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("shots", System.getProperty("shots") ?: "")
                it.maxParallelForks = 2
            }
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation(platform("androidx.compose:compose-bom:2025.12.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

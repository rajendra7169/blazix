import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// The version, the one number to change at each release. Android's version code comes from it, as
// major × 10000 + minor × 100 + patch, so 1.0.0 is 10000 and 1.2.3 is 10203: always higher for a newer
// version while minor and patch stay under 100. The website's android.json gives the same number.
val appVersion = "1.0.0"
val appVersionCode = appVersion.split('.').map(String::toInt).let { (major, minor, patch) -> major * 10000 + minor * 100 + patch }

// The in-app updater, on unless built with -Pblazix.updater=false, as for a store that updates the app itself.
val updater = providers.gradleProperty("blazix.updater").orNull?.toBooleanStrictOrNull() ?: true

// The release key lives only on the machine that publishes: android/keystore.properties and the
// key it names, both ignored by git. Without them a release build is signed with the debug key.
val releaseKey = Properties().apply {
    rootProject.file("android/keystore.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.blazify.video"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.blazify.video"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
        buildConfigField("boolean", "UPDATER", updater.toString())
    }

    signingConfigs {
        if (releaseKey.getProperty("storeFile") != null) {
            create("release") {
                storeFile = file(releaseKey.getProperty("storeFile"))
                storePassword = releaseKey.getProperty("storePassword")
                keyAlias = releaseKey.getProperty("keyAlias")
                keyPassword = releaseKey.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":core"))
    implementation(project(":ui"))
    implementation(libs.coroutines.core)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui.compose)
    implementation(libs.media3.session)
    implementation(libs.lifecycle.service)
}

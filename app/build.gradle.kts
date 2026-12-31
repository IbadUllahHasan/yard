plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "yard.drone.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "yard.drone.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 18
        versionName = "3.0"
        manifestPlaceholders["appLabel"] = "@string/app_name"
    }

    // `-PyardTrial` builds a separate app, such as "Yard 2.2 test". It installs
    // beside the released Yard and beside other versions, and shares nothing
    // with them.
    if (project.hasProperty("yardTrial")) {
        defaultConfig.applicationIdSuffix = ".trial" + defaultConfig.versionName!!.replace(".", "")
        defaultConfig.manifestPlaceholders["appLabel"] = "Yard ${defaultConfig.versionName} test"
    }

    // The release key stays outside this repository. The build reads it from
    // these variables; without them, a release build is signed with the
    // throwaway debug key of the computer it is built on.
    val keyFile = System.getenv("YARD_KEY_FILE")
    if (keyFile != null) {
        signingConfigs.create("release") {
            storeFile = file(keyFile)
            storePassword = System.getenv("YARD_KEY_PASSWORD")
            keyAlias = "yard"
            keyPassword = System.getenv("YARD_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isDebuggable = false
            signingConfig = signingConfigs.getByName(if (keyFile != null) "release" else "debug")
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
    }

    // Using something that Android only got after `minSdk` closes the app on older phones.
    // This way every release build looks for it.
    lint {
        fatal += "NewApi"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    // materials/README.md says what to do when this version changes.
    implementation("com.google.android.filament:filament-android:1.75.1")
    implementation("com.github.mik3y:usb-serial-for-android:3.7.3")

    testImplementation("junit:junit:4.13.2")
}

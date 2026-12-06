plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "fr.valkhes.motamot"
    compileSdk = 34

    defaultConfig {
        applicationId = "fr.valkhes.motamot"
        // Android 4.4: keeps the game playable on old tablets.
        minSdk = 19
        targetSdk = 34
        versionCode = 3
        versionName = "1.2"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Personal project: the release APK is signed with the debug key so it installs directly.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    androidResources {
        // The dictionary is read as a raw stream; keep it uncompressed for fast loading.
        noCompress += "dawg"
    }
}

dependencies {
    implementation(project(":core"))

    // UI smoke tests and screenshots run on the JVM with Robolectric (no emulator needed).
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
}

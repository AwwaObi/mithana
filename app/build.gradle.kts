import java.util.Properties

plugins {
    id("com.android.application")
}

// Release signing key (keystore/ folder). Keep it safe: updates must be signed with the same key.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.adhan.widget"
    compileSdk = 37
    // AGP 9 makes unit tests for one build type only: release, so `testReleaseUnitTest` (the
    // project's usual check, scripts/test-changed.sh) still exists.
    testBuildType = "release"
    lint {
        lintConfig = file("${projectDir}/lint.xml")
    }

    defaultConfig {
        // The Google Play identity: never changes once published.
        applicationId = "io.github.awwaobi.mithana"
        // Android 7.0+ (java.time is back-ported by desugaring below).
        minSdk = 24
        targetSdk = 36
        versionCode = 57
        versionName = "5.4"
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file("keystore/" + keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            // R8 drops the unused library code (most of the app's size was dex) and unused resources.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            // A test copy that installs beside the Play version without touching its data.
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    // Robolectric tests run the real paths (alarms, ringer, settings) with the app's assets and resources.
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

// AGP 9 compiles Kotlin itself; its options sit here (kotlinOptions inside android {} is gone).
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    // The prayer-time calculation, shared with the watch app.
    implementation(project(":core"))
    // Sends the place and settings to Mithana on a paired watch (Data Layer).
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.activity:activity-ktx:1.13.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("com.google.android.material:material:1.14.0")
    // Folding phones: the hinge's place and posture (the Mushaf's tabletop layout).
    implementation("androidx.window:window-java:1.5.1")
    // Google Play's own rating sheet inside the app.
    implementation("com.google.android.play:review-ktx:2.0.2")
    // Google Play in-app updates: offers a new version from the store inside the app.
    implementation("com.google.android.play:app-update-ktx:2.1.0")
    // Quran recitation: ExoPlayer with a media session (background playback, notification, headset keys).
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.media3:media3-datasource:1.5.1")
    implementation("androidx.media3:media3-database:1.5.1")
    testImplementation("junit:junit:4.13.2")
    // Real org.json for unit tests (Android's copy is a stub on the JVM).
    testImplementation("org.json:json:20240303")
    // Tests only (never in the app): Android's alarms, audio and preferences on the JVM, so the
    // alert, quiet-time, backup and widget paths are tested end to end, not just their helpers.
    testImplementation("org.robolectric:robolectric:4.16.1")
}

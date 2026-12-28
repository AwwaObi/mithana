import java.util.Properties

// The watch app (Wear OS). Same applicationId as the phone app: Google Play pairs them by package.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Signed with the phone app's key (Play requires one key for both).
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.adhan.widget.wear"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.awwaobi.mithana"
        // Wear OS 3+.
        minSdk = 30
        targetSdk = 36
        // Its own range so a watch build never takes a phone build's code: 1_000_000 + the phone's.
        versionCode = 1_000_060
        versionName = "6.0"
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file("keystore/" + keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            // Pairs with the phone's test copy (same suffix).
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // :core is built with desugaring (for the phone's Android 7); its users must enable it too.
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

/** The phone's adhkar, one copy for both apps. */
abstract class CopyAdhkar : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val from: RegularFileProperty

    @get:OutputDirectory
    abstract val into: DirectoryProperty

    @TaskAction
    fun copy() {
        from.get().asFile.copyTo(into.get().file("adhkar.json").asFile, overwrite = true)
    }
}

val copyAdhkar = tasks.register<CopyAdhkar>("copyAdhkar") {
    from.set(rootProject.file("app/src/main/assets/adhkar.json"))
}

androidComponents {
    onVariants { it.sources.assets?.addGeneratedSourceDirectory(copyAdhkar, CopyAdhkar::into) }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(project(":core"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.wear.compose:compose-material3:1.7.2")
    implementation("androidx.wear.compose:compose-foundation:1.7.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.core:core-ktx:1.19.1")
    // Splash: the launcher icon on black, also on Wear OS 3 (WO-V15).
    implementation("androidx.core:core-splashscreen:1.2.0")
    // Play services bring an old Fragment; the permission request needs 1.3+.
    implementation("androidx.fragment:fragment:1.9.1")
    // Tile (ProtoLayout) and watch-face complication.
    implementation("androidx.wear.tiles:tiles:1.6.2")
    implementation("androidx.wear.protolayout:protolayout:1.4.2")
    implementation("androidx.wear.protolayout:protolayout-expression:1.4.2")
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.3.0")
    implementation("androidx.concurrent:concurrent-futures:1.3.0")
    // Settings from the phone (Data Layer).
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
}

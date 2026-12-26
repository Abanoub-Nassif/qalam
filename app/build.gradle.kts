plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("app.cash.paparazzi")
}

android {
    namespace = "com.inkwell.notes"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.inkwell.notes"
        minSdk = 24
        targetSdk = 34
        versionCode = 7
        versionName = "1.0.4"
    }

    // One APK for everyone: both ABIs inside, no split downloads.
    splits {
        abi {
            isEnable = false
        }
    }

    signingConfigs {
        // Development builds use a throwaway key committed to the repo: these APKs are never
        // shipped, and anyone rebuilding them gets the same signature, which is fine.
        create("dev") {
            storeFile = rootProject.file("keystore/dev.p12")
            storePassword = "inkwell-dev"
            keyAlias = "inkwell-dev"
            keyPassword = "inkwell-dev"
        }
        // Shipped builds use a private key that only exists in CI secrets. Nothing about it is in
        // the repository: the workflow writes it to a temp file and points INKWELL_KEYSTORE at it.
        create("release") {
            val store = System.getenv("INKWELL_KEYSTORE")
            if (!store.isNullOrBlank() && File(store).exists()) {
                storeFile = File(store)
                storePassword = System.getenv("INKWELL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("INKWELL_KEY_ALIAS") ?: "inkwell"
                keyPassword = System.getenv("INKWELL_KEY_PASSWORD") ?: System.getenv("INKWELL_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("dev")
        }
        release {
            // Only signed when the CI secret is present; an unsigned release is never shipped.
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null }
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Paginated ePub rendering (BSD-3-Clause). 3.0.0 is the last line built with Kotlin 1.9 and
    // minSdk 21, which is what this project's toolchain compiles against.
    implementation("org.readium.kotlin-toolkit:readium-shared:3.0.0")
    implementation("org.readium.kotlin-toolkit:readium-streamer:3.0.0")
    implementation("org.readium.kotlin-toolkit:readium-navigator:3.0.0")
    implementation("androidx.fragment:fragment-ktx:1.6.2")
    implementation("androidx.appcompat:appcompat:1.6.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.4")

    testImplementation("junit:junit:4.13.2")
    // The backup tests run on the JVM, where android.jar's org.json is only a stub.
    testImplementation("org.json:json:20240303")

    // On-device handwriting recognition. Closed source, Google ML Kit (see README).
    implementation("com.google.mlkit:digital-ink-recognition:18.1.0")
}

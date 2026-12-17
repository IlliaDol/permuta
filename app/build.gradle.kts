plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release signing uses the permanent Permuta release keystore (PKCS12, alias "permuta").
// The keystore and its passwords are not part of this repository. Set these environment
// variables before you run assembleRelease:
//   PERMUTA_RELEASE_STORE_FILE      absolute path to permuta-release.p12
//   PERMUTA_RELEASE_STORE_PASSWORD  keystore password
//   PERMUTA_RELEASE_KEY_PASSWORD    key password (defaults to the store password)
//   PERMUTA_RELEASE_KEY_ALIAS       key alias (defaults to "permuta")
val releaseStorePath = System.getenv("PERMUTA_RELEASE_STORE_FILE")?.takeIf { it.isNotBlank() }
val releaseStorePassword = System.getenv("PERMUTA_RELEASE_STORE_PASSWORD")?.takeIf { it.isNotBlank() }
val releaseKeyAlias = System.getenv("PERMUTA_RELEASE_KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "permuta"
val releaseKeyPassword = System.getenv("PERMUTA_RELEASE_KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: releaseStorePassword
val releaseSigningReady = releaseStorePath != null && releaseStorePassword != null && releaseKeyPassword != null

tasks.configureEach {
    if (name == "validateSigningRelease" || name == "packageRelease" || name == "assembleRelease") {
        doFirst {
            if (!releaseSigningReady) {
                throw GradleException(
                    "Release signing is not configured. Set PERMUTA_RELEASE_STORE_FILE and " +
                        "PERMUTA_RELEASE_STORE_PASSWORD (and PERMUTA_RELEASE_KEY_PASSWORD if different).",
                )
            }
            val keystore = file(releaseStorePath!!)
            if (!keystore.isFile) {
                throw GradleException("Release keystore not found: ${keystore.absolutePath}")
            }
        }
    }
}

android {
    namespace = "io.github.illiadol.scramblelock"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.illiadol.scramblelock"
        minSdk = 29
        targetSdk = 37
        versionCode = 11
        versionName = "1.5.5"
    }

    signingConfigs {
        if (releaseSigningReady) {
            create("release") {
                storeFile = file(releaseStorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            isDebuggable = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}

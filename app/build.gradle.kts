import org.gradle.api.tasks.Exec
import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Local-only throwaway keystore for assembleRelease. It lives in the project's build folder
// and is regenerated if missing. Do not use it to publish the app.
val localReleaseKeystore = rootProject.layout.buildDirectory.file("scramblelock-local-release.jks")
val localKeystorePassword = "scramblelock-local"

val generateLocalReleaseKeystore = tasks.register<Exec>("generateLocalReleaseKeystore") {
    val keystoreFile = localReleaseKeystore.get().asFile
    onlyIf { !keystoreFile.exists() }
    doFirst { keystoreFile.parentFile.mkdirs() }
    executable = File(System.getProperty("java.home"), "bin/keytool").absolutePath
    args(
        "-genkeypair",
        "-keystore", keystoreFile.absolutePath,
        "-alias", "scramblelock-local",
        "-keyalg", "RSA",
        "-keysize", "2048",
        "-validity", "10000",
        "-storepass", localKeystorePassword,
        "-keypass", localKeystorePassword,
        "-dname", "CN=Permuta Local Release, O=Permuta, C=US",
    )
}

tasks.configureEach {
    if (name == "validateSigningRelease" || name == "packageRelease" || name == "assembleRelease") {
        dependsOn(generateLocalReleaseKeystore)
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
        versionCode = 8
        versionName = "1.5.2"
    }

    signingConfigs {
        create("release") {
            storeFile = localReleaseKeystore.get().asFile
            storePassword = localKeystorePassword
            keyAlias = "scramblelock-local"
            keyPassword = localKeystorePassword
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
            signingConfig = signingConfigs.getByName("release")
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
}

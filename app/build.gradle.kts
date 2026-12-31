/**
 * MAJOR.MINOR.PATCH: MINOR goes up with every feature update, PATCH with every bug-fix release. The version code is
 * derived from it (1.3.1 -> 10301), so it always grows with the name.
 */
val appVersion = "1.10.0"

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.opencardiag"
    compileSdk {
        // Compose BOM 2026.12 requires API 37.1.
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.opencardiag"
        // Android 8.0: adaptive launcher icon, and covers almost all phones still in use in Iran.
        minSdk = 26
        targetSdk = 37
        versionName = appVersion
        versionCode =
            appVersion.split(".").map(String::toInt).let { (major, minor, patch) ->
                major * 10_000 + minor * 100 + patch
            }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The app switches language itself, so every language must be in the install, not a Play language split.
    bundle {
        language {
            enableSplit = false
        }
    }

    buildFeatures {
        compose = true
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
        checkDependencies = true
        // Version checks need network access to Google's repository and change daily; not a code problem.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

dependencies {
    implementation(project(":core:obd"))
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}

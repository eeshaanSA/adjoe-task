plugins {
    alias(libs.plugins.android.application)
    // Kotlin itself is built into the Android Gradle Plugin since version 9.
    // Only the Compose compiler plugin still has to be applied.
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.adjoetest.app"
    compileSdk = 35

    defaultConfig {
        // Must stay exactly "com.adjoetest.app". adjoe ties the SDK hash to
        // this application ID, and the SDK will not initialize under any other.
        applicationId = "com.adjoetest.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Lets us use java.time (for "days left" on a game) on Android 7,
        // where it is not part of the system yet.
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        // Generates BuildConfig.DEBUG, used in PlaytimeConfig.
        buildConfig = true
    }

    testOptions {
        // Unit tests run on the laptop, where android.util.Log does not exist.
        // This makes such calls do nothing instead of throwing.
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.adjoe.sdk)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.coil.compose)
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

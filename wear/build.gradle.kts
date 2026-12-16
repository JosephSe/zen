plugins {
    alias(libs.plugins.zen.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Optional Pixel Watch companion (plan 0003 K5). Same application id and signing key as `:app`, as
// the Wearable Data Layer requires. Talks to the phone over Bluetooth only: no INTERNET permission.
android {
    namespace = "dev.zen.wear"

    defaultConfig {
        applicationId = "dev.zen.app"
        // Wear OS 3+ (Pixel Watch 1st gen shipped on Wear OS 3.5, API 30).
        minSdk = 30
        versionCode = 1
        versionName = "1.0.0"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(projects.core.wrist)
    implementation(projects.core.input)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.health.services.client)
    implementation(libs.androidx.wear)
    implementation(libs.androidx.wear.ongoing)
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)

    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
}

plugins {
    alias(libs.plugins.zen.android.library)
}

// Phone ↔ Pixel Watch protocol (plan 0003 §5), shared by the phone features and `:wear`. Plain
// Kotlin plus the Data Layer `MessageClient`: Bluetooth only, no network.
android {
    namespace = "dev.zen.core.wrist"

    defaultConfig {
        // `:wear` runs on Wear OS 3+ (API 30); the phone modules stay at API 34.
        minSdk = 30
    }
}

dependencies {
    api(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
}

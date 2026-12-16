plugins {
    alias(libs.plugins.zen.android.library)
}

android {
    namespace = "dev.zen.core.input"
    defaultConfig { minSdk = 30 }
}

dependencies {
    testImplementation(libs.truth)
}

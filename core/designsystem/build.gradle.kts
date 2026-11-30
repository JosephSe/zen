plugins {
    alias(libs.plugins.zen.android.library)
    alias(libs.plugins.zen.android.compose)
}

android {
    namespace = "dev.zen.core.designsystem"
}

dependencies {
    implementation(libs.androidx.core.ktx)
}

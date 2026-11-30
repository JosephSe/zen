plugins {
    alias(libs.plugins.zen.android.library)
    alias(libs.plugins.zen.android.hilt)
}

android {
    namespace = "dev.zen.core.scheduling"
}

dependencies {
    implementation(projects.core.common)
}

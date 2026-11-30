plugins {
    alias(libs.plugins.zen.android.library)
    alias(libs.plugins.zen.android.hilt)
    alias(libs.plugins.zen.android.room)
}

android {
    namespace = "dev.zen.core.database"
}

dependencies {
    implementation(projects.core.common)
}

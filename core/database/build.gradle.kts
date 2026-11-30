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

    testImplementation(projects.core.testing)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.truth)
}

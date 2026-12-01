plugins {
    alias(libs.plugins.zen.android.library)
    alias(libs.plugins.zen.android.hilt)
}

android {
    namespace = "dev.zen.core.audio"
}

dependencies {
    api(projects.core.common)
    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.truth)
    testImplementation(libs.turbine)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
}

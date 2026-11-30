plugins {
    alias(libs.plugins.zen.android.library)
    alias(libs.plugins.zen.android.hilt)
}

android {
    namespace = "dev.zen.core.datastore"
}

dependencies {
    api(projects.core.common)
    api(projects.core.audio)
    implementation(libs.androidx.datastore.preferences)

    testImplementation(projects.core.testing)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.turbine)
    testImplementation(libs.truth)
}

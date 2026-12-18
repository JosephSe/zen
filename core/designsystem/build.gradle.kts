plugins {
    alias(libs.plugins.zen.android.library)
    alias(libs.plugins.zen.android.compose)
}

android {
    namespace = "dev.zen.core.designsystem"
}

dependencies {
    api(projects.core.common)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    api(libs.androidx.compose.material.icons.extended)

    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.truth)
}

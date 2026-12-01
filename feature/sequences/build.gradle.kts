plugins {
    alias(libs.plugins.zen.android.feature)
}

android {
    namespace = "dev.zen.feature.sequences"
}

dependencies {
    implementation(projects.core.database)
    implementation(projects.core.datastore)
    implementation(projects.core.audio)
    implementation(projects.core.scheduling)
    implementation(projects.core.wrist)
    implementation(libs.reorderable)

    testImplementation(projects.core.testing)
    testImplementation(libs.room.runtime)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.truth)
    testImplementation(libs.turbine)
}

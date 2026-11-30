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

    testImplementation(projects.core.testing)
}

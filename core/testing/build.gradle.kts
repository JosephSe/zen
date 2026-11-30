plugins {
    alias(libs.plugins.zen.android.library)
}

android {
    namespace = "dev.zen.core.testing"
}

dependencies {
    implementation(projects.core.common)
    implementation(libs.junit)
    implementation(libs.kotlinx.coroutines.test)
}

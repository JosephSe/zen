plugins {
    alias(libs.plugins.zen.android.library)
}

android {
    namespace = "dev.zen.core.testing"
}

dependencies {
    api(projects.core.common)
    api(libs.junit)
    api(libs.kotlinx.coroutines.test)
}

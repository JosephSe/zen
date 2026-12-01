import java.util.Properties

plugins {
    alias(libs.plugins.zen.android.application)
    alias(libs.plugins.zen.android.compose)
    alias(libs.plugins.zen.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Release signing comes from the git-ignored `local.properties` (see README "Release Build &
 * Signing"). Without it, `assembleRelease` still produces an installable R8 build signed with the
 * debug key, so it can replace a debug install in place for on-device verification.
 */
val releaseSigning: Map<String, String>? =
    rootProject
        .file("local.properties")
        .takeIf { it.isFile }
        ?.let { file -> Properties().apply { file.inputStream().use(::load) } }
        ?.let { props ->
            val keys = listOf("zen.release.storeFile", "zen.release.storePassword", "zen.release.keyAlias", "zen.release.keyPassword")
            keys.associateWith { props.getProperty(it).orEmpty() }.takeIf { values -> values.values.all { it.isNotBlank() } }
        }

android {
    namespace = "dev.zen.app"

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                storeFile = rootProject.file(releaseSigning.getValue("zen.release.storeFile"))
                storePassword = releaseSigning.getValue("zen.release.storePassword")
                keyAlias = releaseSigning.getValue("zen.release.keyAlias")
                keyPassword = releaseSigning.getValue("zen.release.keyPassword")
            }
        }
    }

    defaultConfig {
        applicationId = "dev.zen.app"
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig =
                if (releaseSigning != null) {
                    signingConfigs.getByName("release")
                } else {
                    logger.warn("Zen: zen.release.* not set in local.properties; signing release with the debug key.")
                    signingConfigs.getByName("debug")
                }
        }
    }
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.designsystem)
    implementation(projects.core.database)
    implementation(projects.core.datastore)
    implementation(projects.core.audio)
    implementation(projects.core.scheduling)
    implementation(projects.core.wrist)
    implementation(projects.feature.sequences)
    implementation(projects.feature.liminal)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(projects.core.testing)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.datastore.preferences)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.truth)
    testImplementation(libs.turbine)
}

plugins {
    alias(libs.plugins.zen.android.library)
    alias(libs.plugins.zen.android.hilt)
}

android {
    namespace = "dev.zen.core.common"
    buildFeatures.buildConfig = true
    val disabled =
        providers
            .gradleProperty("zen.disabledTrials")
            .orNull
            .orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    val trials = setOf("REHEARSE", "FIT", "WHISPER", "BED_TURN", "LATE_CHIME", "DREAMS", "HORIZON", "HARMONIC")
    require(trials.containsAll(disabled)) { "Unknown Zen trials: ${disabled - trials}" }
    trials.forEach { trial ->
        defaultConfig.buildConfigField("boolean", trial, (trial !in disabled).toString())
    }
}

dependencies {
    api(projects.core.input)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.truth)
}

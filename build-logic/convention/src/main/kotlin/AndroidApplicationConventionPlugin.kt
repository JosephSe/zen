import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.application")
            // Note: AGP 9.x includes built-in Kotlin; do not apply legacy kotlin-android plugin.

            extensions.configure<ApplicationExtension> {
                compileSdk =
                    libs
                        .findVersion("compileSdk")
                        .get()
                        .requiredVersion
                        .toInt()

                defaultConfig {
                    minSdk =
                        libs
                            .findVersion("minSdk")
                            .get()
                            .requiredVersion
                            .toInt()
                    targetSdk =
                        libs
                            .findVersion("targetSdk")
                            .get()
                            .requiredVersion
                            .toInt()
                    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                }

                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_21
                    targetCompatibility = JavaVersion.VERSION_21
                }

                testOptions {
                    unitTests {
                        isIncludeAndroidResources = true
                    }
                }

                lint {
                    lintConfig = rootProject.file("lint.xml")
                    abortOnError = true
                }

                configureRelease(target, this)
            }

            configureKotlinJvm21()

            dependencies {
                add("testImplementation", libs.findLibrary("junit").get())
            }
        }
    }
}

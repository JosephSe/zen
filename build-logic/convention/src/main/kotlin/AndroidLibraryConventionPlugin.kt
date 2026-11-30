import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.library")
            // Note: AGP 9.x includes built-in Kotlin; do not apply legacy kotlin-android plugin.

            extensions.configure<LibraryExtension> {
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
            }

            configureKotlinJvm21()

            tasks.withType<Test>().configureEach {
                failOnNoDiscoveredTests.set(false)
            }

            dependencies {
                add("testImplementation", libs.findLibrary("junit").get())
            }
        }
    }
}

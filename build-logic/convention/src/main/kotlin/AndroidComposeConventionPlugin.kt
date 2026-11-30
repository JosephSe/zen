import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

class AndroidComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

            var dependenciesConfigured = false
            val configureComposeDependencies = {
                if (!dependenciesConfigured) {
                    dependenciesConfigured = true
                    dependencies {
                        val bom = libs.findLibrary("androidx-compose-bom").get()
                        add("implementation", platform(bom))
                        add("androidTestImplementation", platform(bom))
                        add("implementation", libs.findLibrary("androidx-compose-ui").get())
                        add("implementation", libs.findLibrary("androidx-compose-ui-graphics").get())
                        add("implementation", libs.findLibrary("androidx-compose-ui-tooling-preview").get())
                        add("implementation", libs.findLibrary("androidx-compose-material3").get())
                        add("debugImplementation", libs.findLibrary("androidx-compose-ui-tooling").get())
                        add("debugImplementation", libs.findLibrary("androidx-compose-ui-test-manifest").get())
                    }
                }
            }

            pluginManager.withPlugin("com.android.application") {
                extensions.configure<ApplicationExtension> {
                    buildFeatures {
                        compose = true
                    }
                }
                configureComposeDependencies()
            }
            pluginManager.withPlugin("com.android.library") {
                extensions.configure<LibraryExtension> {
                    buildFeatures {
                        compose = true
                    }
                }
                configureComposeDependencies()
            }
        }
    }
}

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Project
import java.util.Properties

private val releaseSigningKeys =
    listOf("zen.release.storeFile", "zen.release.storePassword", "zen.release.keyAlias", "zen.release.keyPassword")

/**
 * The release build of every application module: R8 with resource shrinking, and the signing key
 * from the git-ignored `local.properties` (see README "Release Build & Signing"). Phone and watch
 * must share it, as the Wearable Data Layer only connects apps with the same id and certificate.
 * Without it, `assembleRelease` still produces an installable R8 build signed with the debug key,
 * so it can replace a debug install in place for on-device verification.
 */
internal fun configureRelease(
    project: Project,
    android: ApplicationExtension,
) {
    val signing =
        project.rootProject
            .file("local.properties")
            .takeIf { it.isFile }
            ?.let { file -> Properties().apply { file.inputStream().use(::load) } }
            ?.let { props ->
                releaseSigningKeys
                    .associateWith { props.getProperty(it).orEmpty() }
                    .takeIf { values -> values.values.all { it.isNotBlank() } }
            }

    with(android) {
        if (signing != null) {
            signingConfigs.create("release") {
                storeFile = project.rootProject.file(signing.getValue("zen.release.storeFile"))
                storePassword = signing.getValue("zen.release.storePassword")
                keyAlias = signing.getValue("zen.release.keyAlias")
                keyPassword = signing.getValue("zen.release.keyPassword")
            }
        }

        buildTypes.getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig =
                if (signing != null) {
                    signingConfigs.getByName("release")
                } else {
                    project.logger.warn(
                        "Zen: zen.release.* not set in local.properties; signing ${project.path} release with the debug key.",
                    )
                    signingConfigs.getByName("debug")
                }
        }
    }
}

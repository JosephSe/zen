pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Zen"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":app")
include(":core:common")
include(":core:input")
include(":core:designsystem")
include(":core:database")
include(":core:datastore")
include(":core:audio")
include(":core:scheduling")
include(":core:testing")
include(":core:wrist")
include(":feature:sequences")
include(":feature:liminal")
include(":wear")

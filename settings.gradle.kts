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

rootProject.name = "Kouhi"
include(
    ":app",
    ":core:database",
    ":core:design",
    ":core:documents",
    ":core:model",
    ":core:player",
    ":core:reader",
    ":core:repository",
    ":feature:library",
    ":feature:detail",
    ":feature:reader",
    ":feature:settings",
)

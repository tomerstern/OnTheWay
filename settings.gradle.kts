pluginManagement {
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

rootProject.name = "OnTheWay"

include(
    ":app",
    ":core:domain",
    ":core:data",
    ":core:ui",
    ":feature:packages",
    ":feature:suggestions",
    ":feature:details",
    ":feature:archive",
    ":feature:settings",
    ":feature:onboarding",
)

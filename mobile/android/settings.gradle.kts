pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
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

rootProject.name = "wepo-android"

include(":app")
include(":design-system")
include(":core")
include(":navigation")
include(":feature:auth")
include(":feature:messages")
include(":feature:contacts")
include(":feature:workbench")
include(":feature:me")
include(":feature:accel")

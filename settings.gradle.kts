pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google\\.android.*")
                includeGroupByRegex("com\\.google\\.testing.*")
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
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google\\.android.*")
                includeGroupByRegex("com\\.google\\.testing.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "vps-claude-console"

include(":domain")
include(":remote")

// The Android app module needs the Android SDK and Google's Maven repository.
// Pass -Pvcc.jvmOnly=true to build and test only the pure-Kotlin modules
// (useful on machines without the Android SDK).
if (providers.gradleProperty("vcc.jvmOnly").orNull != "true") {
    include(":app")
}

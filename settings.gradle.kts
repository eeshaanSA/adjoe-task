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
        // The Playtime SDK is not on Maven Central. adjoe hosts it in its own
        // repository. The content filter means Gradle only asks this server
        // for adjoe artifacts and nothing else.
        maven {
            url = uri("https://releases.adjoe.io/maven")
            content { includeGroupByRegex("io\\.adjoe.*") }
        }
    }
}

rootProject.name = "FitStep"
include(":app")

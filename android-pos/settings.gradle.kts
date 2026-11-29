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

        // Espejo de Maven Central para evitar bloqueos 429
        maven {
            url = uri("https://maven-central-eu.storage-download.googleapis.com/maven2/")
        }

        mavenCentral()
    }
}

rootProject.name = "ComercioPOS"
include(":app")

pluginManagement {
    repositories {
        google()
        // Espelho oficial do Maven Central (Google): evita o erro 429 do Maven Central no CI
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Espelho oficial do Maven Central (Google): evita o erro 429 do Maven Central no CI
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        mavenCentral()
    }
}
rootProject.name = "Syncronag"
include(":app")

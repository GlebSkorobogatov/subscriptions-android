pluginManagement {
    repositories {
        // KSP is published to Central. Resolve its marker before querying Google's repository.
        maven {
            name = "KspMavenCentral"
            url = uri("https://repo1.maven.org/maven2")
            content { includeGroup("com.google.devtools.ksp") }
        }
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

rootProject.name = "SubscriptionTracker"
include(":app")

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// No dependencyResolutionManagement block — using allprojects in top-level build.gradle.kts

rootProject.name = "ZenithTV"
include(":app")

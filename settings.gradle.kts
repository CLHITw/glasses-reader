pluginManagement {
    repositories {
        if (System.getenv("CORE_ONLY") == null) google()
        mavenCentral()
        if (System.getenv("CORE_ONLY") != null) maven { url = uri("https://repo1.maven.org/maven2") }
        gradlePluginPortal()
    }
    plugins {
        id("com.android.application") version "8.7.3"
        id("org.jetbrains.kotlin.android") version "2.0.21"
        id("org.jetbrains.kotlin.jvm") version "2.0.21"
        id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (System.getenv("CORE_ONLY") == null) google()
        mavenCentral()
        if (System.getenv("CORE_ONLY") != null) maven { url = uri("https://repo1.maven.org/maven2") }
        // Rokid CXR-M SDK (only used by the "glasses" flavor of :app).
        if (System.getenv("CORE_ONLY") == null) maven { url = uri("https://maven.rokid.com/repository/maven-public/") }
    }
}

rootProject.name = "glasses-reader"
include(":core")
// Set CORE_ONLY=1 to build and test the pure-Kotlin core without an Android SDK.
if (System.getenv("CORE_ONLY") == null) include(":app")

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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.10.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}

rootProject.name = "My Application"
include(":app")
include(":baselineprofile")
include(":vpn-core")
include(":vpn-android")

// Franklin design system: the one shared by every ROM UI app (Settings, Setup, IME, Voice).
// Compiled from source in the ROM tree, never copied. Override with -Pfranklin.coreUiDir=<path>.
val franklinCoreUiDir = listOfNotNull(
    providers.gradleProperty("franklin.coreUiDir").orNull,
    "../franklin-aosp17-base/device/jio/franklin/tv-ui/core-ui", // workspace layout
    "../../device/jio/franklin/tv-ui/core-ui",                 // inside franklin-aosp17-base/apps/
).map { file(it) }.firstOrNull { it.resolve("build.gradle.kts").isFile }
    ?: error("Franklin core-ui not found; set franklin.coreUiDir to tv-ui/core-ui in the ROM tree")
include(":franklin-core-ui")
project(":franklin-core-ui").projectDir = franklinCoreUiDir

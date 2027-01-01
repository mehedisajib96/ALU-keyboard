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

rootProject.name = "ALUKeyboard"

// Android phone app only. Desktop targets and PC-only tooling are intentionally not included.
include(":app-shell")
include(":keyboard-core")
include(":keyboard-ui")
include(":engine-platform")
include(":bangla-engine")
include(":suggestion-engine")
include(":core-data")
include(":clipboard-manager")
include(":emoji-engine")
include(":voice-input")
include(":media")
include(":theme-engine")

// On-device Android performance tests and Baseline Profile generation.
include(":benchmark")

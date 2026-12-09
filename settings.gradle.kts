pluginManagement {
    val shadowjarVersion = providers.gradleProperty("shadowjar_version").get()
    val pluginLombokVersion = providers.gradleProperty("plugin_lombok_version").get()

    repositories {
        gradlePluginPortal()
        mavenCentral()
    }

    plugins {
        id("com.gradleup.shadow") version shadowjarVersion
        id("io.freefair.lombok") version pluginLombokVersion
    }
}

rootProject.name = providers.gradleProperty("project_name").get()

include("core", "plugin")

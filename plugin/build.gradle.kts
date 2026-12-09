val javaVersion = providers.gradleProperty("java_version").get().toInt()
val projectName = providers.gradleProperty("project_name").get()
val relocatedPattern = providers.gradleProperty("relocated_pattern").get()
val spigotVersion = providers.gradleProperty("spigot_version").get()
val townyVersion = providers.gradleProperty("towny_version").get()
val bluemapApiVersion = providers.gradleProperty("bluemap_api_version").get()
val placeholderApiVersion = providers.gradleProperty("placeholderapi_version").get()
val flectonePulseApiVersion = providers.gradleProperty("flectonepulse_api_version").get()
val adventureApiVersion = providers.gradleProperty("adventure_api_version").get()
val junitBomVersion = providers.gradleProperty("junit_bom_version").get()

plugins {
    id("com.gradleup.shadow")
}

// The optional Pulse API uses Java 25. The shipped addon targets Java 21.
configurations.compileClasspath {
    attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, javaVersion)
}

repositories {
    maven("https://hub.spigotmc.org/nexus/content/repositories/snapshots/") {
        content { includeGroup("org.spigotmc") }
    }
    maven("https://repo.glaremasters.me/repository/towny/") {
        content { includeGroup("com.palmergames.bukkit.towny") }
    }
    maven("https://repo.bluecolored.de/releases") {
        content { includeGroup("de.bluecolored") }
    }
    maven("https://repo.extendedclip.com/releases/") {
        content { includeGroup("me.clip") }
    }
}

dependencies {
    implementation(project(":core"))
    compileOnly("org.spigotmc:spigot-api:$spigotVersion")
    compileOnly("com.palmergames.bukkit.towny:towny:$townyVersion") { isTransitive = false }
    compileOnly("net.kyori:adventure-api:$adventureApiVersion")
    compileOnly("de.bluecolored:bluemap-api:$bluemapApiVersion")
    compileOnly("me.clip:placeholderapi:$placeholderApiVersion") { isTransitive = false }
    compileOnly("net.flectone.pulse:api:$flectonePulseApiVersion") { isTransitive = false }

    testImplementation("org.spigotmc:spigot-api:$spigotVersion")
    testImplementation("com.palmergames.bukkit.towny:towny:$townyVersion") { isTransitive = false }
    testImplementation("de.bluecolored:bluemap-api:$bluemapApiVersion")
    testImplementation(platform("org.junit:junit-bom:$junitBomVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val pluginVersion = project.version.toString()

tasks.processResources {
    inputs.property("version", pluginVersion)
    filesMatching("plugin.yml") {
        expand("version" to pluginVersion)
    }
}

tasks.jar {
    enabled = false
}

tasks.shadowJar {
    archiveBaseName.set(projectName)
    archiveClassifier.set("")
    relocate("org.locationtech.jts", "$relocatedPattern.jts")
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

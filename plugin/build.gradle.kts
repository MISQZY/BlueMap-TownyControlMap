plugins {
    java
    alias(libs.plugins.shadow)
}

// The optional Pulse API uses Java 25. The shipped addon targets Java 21.
configurations.compileClasspath {
    attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25)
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
    compileOnly(libs.bukkit.api)
    compileOnly(libs.towny) { isTransitive = false }
    compileOnly(libs.adventure.api)
    compileOnly(libs.bluemap.api)
    compileOnly(libs.placeholder.api) { isTransitive = false }
    compileOnly(libs.flectonepulse.api) { isTransitive = false }
    testImplementation(libs.bukkit.api)
    testImplementation(libs.towny) { isTransitive = false }
    testImplementation(libs.bluemap.api)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.test {
    useJUnitPlatform()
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
    archiveBaseName.set(rootProject.name)
    archiveClassifier.set("")
    relocate("org.locationtech.jts", "org.misqzy.townycontrolmap.libs.jts")
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

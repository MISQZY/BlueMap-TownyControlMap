plugins {
    base
    id("com.gradleup.shadow") apply false
    id("io.freefair.lombok") apply false
}

val mavenGroup = providers.gradleProperty("maven_group").get()
val projectVersion = providers.gradleProperty("project_version").get()
val javaVersion = providers.gradleProperty("java_version").get().toInt()
val targetJavaVersion = providers.gradleProperty("target_java_version").get().toInt()
val lombokVersion = providers.gradleProperty("lombok_version").get()
val jspecifyVersion = providers.gradleProperty("jspecify_version").get()

allprojects {
    group = mavenGroup
    version = projectVersion
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "java-library")
    apply(plugin = "io.freefair.lombok")

    repositories {
        mavenCentral()
    }

    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion.set(JavaLanguageVersion.of(javaVersion))
    }

    dependencies {
        "compileOnly"("org.jspecify:jspecify:$jspecifyVersion")
        "testCompileOnly"("org.jspecify:jspecify:$jspecifyVersion")
        "compileOnly"("org.projectlombok:lombok:$lombokVersion")
        "annotationProcessor"("org.projectlombok:lombok:$lombokVersion")
        "testCompileOnly"("org.projectlombok:lombok:$lombokVersion")
        "testAnnotationProcessor"("org.projectlombok:lombok:$lombokVersion")
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(targetJavaVersion)
        options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-processing"))
    }

    tasks.withType<AbstractArchiveTask>().configureEach {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }
}

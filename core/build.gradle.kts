val jtsCoreVersion = providers.gradleProperty("jts_core_version").get()
val junitBomVersion = providers.gradleProperty("junit_bom_version").get()

dependencies {
    implementation("org.locationtech.jts:jts-core:$jtsCoreVersion")

    testImplementation(platform("org.junit:junit-bom:$junitBomVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

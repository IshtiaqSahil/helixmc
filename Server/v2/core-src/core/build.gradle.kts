dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.272-stable")
    // Paper ships this JDBC driver in its libraries folder, so it is not bundled into HelixCore.jar.
    compileOnly("org.xerial:sqlite-jdbc:3.49.1.0")
    implementation(project(":api"))

    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.xerial:sqlite-jdbc:3.49.1.0")
}

tasks.test {
    useJUnitPlatform()
}

tasks.jar {
    archiveFileName.set("HelixCore.jar")
    dependsOn(":api:jar")
    // Lazy, so api.jar exists by the time it is unpacked into the plugin jar.
    from({ configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) } })
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

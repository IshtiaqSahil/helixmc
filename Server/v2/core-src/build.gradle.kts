subprojects {
    apply(plugin = "java-library")
    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
    }
    // Paper 26.3 API requires Java 25+. Compile for Java 25 bytecode using whatever JDK runs Gradle (JDK 26 here).
    tasks.withType<JavaCompile> { options.release.set(25) }
}

// ./gradlew deploy  -> builds HelixCore.jar and copies it into the server's plugins folder.
tasks.register<Copy>("deploy") {
    dependsOn(":core:jar")
    from(project(":core").tasks.named("jar"))
    into(layout.projectDirectory.dir("../plugins"))
}

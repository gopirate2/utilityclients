plugins {
    java
}

repositories {
    mavenCentral()
}

// com.sun.tools.attach lives in the jdk.attach module, which every JDK ships.
// Nothing to declare; a plain JRE cannot run this, which is the point of saying so.

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-serial"))
}

tasks.jar {
    archiveFileName.set("attacher.jar")

    manifest {
        attributes(
            "Main-Class" to "dev.ollie.inject.Attacher",
            "Implementation-Title" to "ollie-inject attacher",
            "Implementation-Version" to project.version
        )
    }
}

plugins {
    base
}

// Both jars land in the root build/libs. The attacher looks for agent.jar next to
// itself, so keeping them in one directory is not cosmetic — it is the lookup.
tasks.register<Copy>("buildAll") {
    group = "build"
    description = "Builds agent.jar and attacher.jar into build/libs."
    dependsOn(":agent:jar", ":attacher:jar")

    from(project(":agent").layout.buildDirectory.dir("libs"))
    from(project(":attacher").layout.buildDirectory.dir("libs"))
    into(layout.buildDirectory.dir("libs"))
}

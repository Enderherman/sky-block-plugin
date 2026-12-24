// SG-Lingdi：领地面板（Residence）和地皮面板（PlotSquared）
version = "1.3.0"

dependencies {
    compileOnly("com.intellectualsites.plotsquared:plotsquared-core:7.6.1") { isTransitive = false }
    compileOnly("com.google.inject:guice:7.0.0") { isTransitive = false }
    compileOnly("com.sk89q.worldedit:worldedit-core:7.3.15") { isTransitive = false }
    compileOnly(project(":stubs:residence"))
}

tasks.processResources {
    val props = mapOf(
        "version" to project.version,
        "apiVersion" to project.property("paperApiVersion"),
    )
    inputs.properties(props)
    filesMatching("plugin.yml") { expand(props) }
}

tasks.jar {
    archiveBaseName.set("SG-Lingdi")
}

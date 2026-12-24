// SG-ResTool：控制台工具，按坐标建服务器领地、设标记（/sgres）。只在搭建时用，玩家用不到
version = "1.0.0"

dependencies {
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
    archiveBaseName.set("SG-ResTool")
}

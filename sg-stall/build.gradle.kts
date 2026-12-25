// SG-Stall：主线程卡住时记下所有线程和锁。只读不改，不依赖别的插件，查完问题可以直接删掉
version = "1.0.0"

tasks.processResources {
    val props = mapOf(
        "version" to project.version,
        "apiVersion" to project.property("paperApiVersion"),
    )
    inputs.properties(props)
    filesMatching("plugin.yml") { expand(props) }
}

tasks.jar {
    archiveBaseName.set("SG-Stall")
}

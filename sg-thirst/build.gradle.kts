// SG-Thirst：酸岛口渴值，喝净化水补充
version = "1.1.0"

dependencies {
    compileOnly("me.clip:placeholderapi:${property("placeholderApiVersion")}")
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
    archiveBaseName.set("SG-Thirst")
}

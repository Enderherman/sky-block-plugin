// SG-Surv：生存一区专用小功能（演武场 PVP 区域、资源世界复活、/rtp、传送点、资源世界定时重置）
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
    archiveBaseName.set("SG-Surv")
}

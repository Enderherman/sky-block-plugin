// SG-Lingdi：领地管理菜单（Residence 领地列表 + 单块管理）
version = "1.1.0"

dependencies {
    compileOnly(files("../sg-board/libs/Residence6.0.4.2.jar"))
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

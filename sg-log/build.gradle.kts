// SG-Log：控制台（面板）只看玩家行为，刷屏内容静默；logs 文件照旧写全量
version = "1.0.0"

dependencies {
    compileOnly("org.apache.logging.log4j:log4j-core:2.26.0")
    testImplementation("org.apache.logging.log4j:log4j-core:2.26.0")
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
    archiveBaseName.set("SG-Log")
}

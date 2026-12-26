// SG-Gengxin：给回来的玩家看他不在时更新了什么，/gengxin 翻全部。每批更新一个 yml，见 src/main/resources/updates/README.txt
version = "1.0.0"

sourceSets.main { java.srcDir("../shared/yaml/src") }

tasks.processResources {
    val props = mapOf(
        "version" to project.version,
        "apiVersion" to project.property("paperApiVersion"),
    )
    inputs.properties(props)
    filesMatching("plugin.yml") { expand(props) }
}

tasks.jar {
    archiveBaseName.set("SG-Gengxin")
}

// SG-Chat：把玩家聊天和私聊改成系统消息发出，解决离线客户端收聊天时卡一下的问题。
// 不连数据库，不依赖 sg-common，聊天格式仍由 SG-Hub 决定。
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
    archiveBaseName.set("SG-Chat")
}

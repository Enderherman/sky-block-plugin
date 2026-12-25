// SG-ChunkFix：救活 Paper 区块系统里丢了生成任务的区块（PaperMC/Paper#14520）。Paper 修好后可以直接删掉。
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
    archiveBaseName.set("SG-ChunkFix")
}

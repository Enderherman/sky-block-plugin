// SG-IceWater：岛屿世界打碎冰留水、主城免费附魔台、铁块电梯、/baltop 金币榜（不依赖 sg-common，不连数据库）
version = "1.2.1"

dependencies {
    compileOnly("com.github.MilkBowl:VaultAPI:${property("vaultApiVersion")}") {
        isTransitive = false
    }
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
    archiveBaseName.set("SG-IceWater")
}

// SG-Choujiang：抽奖。只收游戏金币和活动送的券；头奖 1%，50 次保底，每 30 天换一期。
version = "1.0.0"

sourceSets.main { java.srcDir("../shared/yaml/src") }

dependencies {
    compileOnly("com.github.MilkBowl:VaultAPI:${property("vaultApiVersion")}") { isTransitive = false }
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
    archiveBaseName.set("SG-Choujiang")
}

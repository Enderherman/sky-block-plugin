// SG-PvE：刷怪塔玩法（连杀、悬赏板、随机事件、怪物词缀、图鉴、组队加成）。
// 不改 SG-RPG：基础击杀奖励仍由 SG-RPG 发，这里只发「额外」的部分（读 SG-RPG/config.yml 的 mob-rewards 做基数）。
version = "1.0.0"

repositories {
    maven("https://mvn.lumine.io/repository/maven-public/")
}

dependencies {
    compileOnly("dev.aurelium:auraskills-api-bukkit:${property("auraSkillsApiVersion")}")
    compileOnly("io.lumine:Mythic-Dist:${property("mythicVersion")}") {
        isTransitive = false
    }
    compileOnly("com.github.MilkBowl:VaultAPI:${property("vaultApiVersion")}") {
        isTransitive = false
    }
    compileOnly("me.clip:placeholderapi:${property("placeholderApiVersion")}") {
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
    archiveBaseName.set("SG-PvE")
}

// SG-Abyss：生存一区「深渊之塔」肉鸽爬塔（单人试玩版）。独立插件，不改 SG-RPG；数据存插件目录 yml
version = "0.1.0"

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
    archiveBaseName.set("SG-Abyss")
}

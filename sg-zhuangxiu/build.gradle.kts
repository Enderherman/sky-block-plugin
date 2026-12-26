// SG-Zhuangxiu：盔甲架摆姿势的界面和头颅杂货铺。坐下、躺下用现成的 GSit。
version = "1.0.0"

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
    archiveBaseName.set("SG-Zhuangxiu")
}

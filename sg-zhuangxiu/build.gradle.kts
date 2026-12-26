// SG-Zhuangxiu：盔甲架摆姿势的界面和头颅杂货铺。坐下、躺下用现成的 GSit。
version = "1.0.3"

repositories {
    maven("https://repo.codemc.org/repository/bentoboxworld/")
}

dependencies {
    compileOnly("world.bentobox:bentobox:3.25.0") { isTransitive = false }
    compileOnly(files("../sg-guild/build/classes/java/main") { builtBy(":sg-guild:compileJava") })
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

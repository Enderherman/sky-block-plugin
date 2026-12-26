// SG-Yewai：资源世界野外奇遇（野外精英、随机事件）。怪物外观和技能在 MythicMobs，掉落和节奏在本插件 config.yml。
version = "1.3.0"

repositories {
    maven("https://mvn.lumine.io/repository/maven-public/")
    maven("https://repo.magmaguy.com/releases")
}

sourceSets.main { java.srcDir("../shared/yaml/src") }

dependencies {
    compileOnly("dev.aurelium:auraskills-api-bukkit:${property("auraSkillsApiVersion")}")
    compileOnly("io.lumine:Mythic-Dist:${property("mythicVersion")}") {
        isTransitive = false
    }
    compileOnly("com.sk89q.worldedit:worldedit-core:7.3.15") { isTransitive = false }
    compileOnly("com.magmaguy:BetterStructures:2.7.19@jar") // @jar：要和线上一样把依赖打进去的那个包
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
    archiveBaseName.set("SG-Yewai")
}

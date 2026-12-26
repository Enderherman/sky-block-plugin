// SG-Yu：各水域不同的钓鱼加成、40 种鱼和鱼类图鉴。钓鱼大赛在 SG-Quest 里，这里把鱼的长度报过去。
version = "1.1.0"

repositories {
    maven("https://mvn.lumine.io/repository/maven-public/")
}

sourceSets.main { java.srcDir("../shared/yaml/src") }

dependencies {
    compileOnly(project(":sg-quest"))
    compileOnly(project(":sg-taoyuan"))
    compileOnly("dev.aurelium:auraskills-api-bukkit:${property("auraSkillsApiVersion")}")
    compileOnly("io.lumine:Mythic-Dist:${property("mythicVersion")}") { isTransitive = false }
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
    archiveBaseName.set("SG-Yu")
}

// SG-RPG：AuraSkills / MythicMobs 与军衔 SG-Rank 的联动（不依赖 sg-common，不连数据库）
// 军衔只通过 PlaceholderAPI 读（%sgrank_level%）、通过控制台指令加经验，和 SG-Rank 互不依赖
version = "1.14.1"

// yml 存档的安全读写，和别的插件共用一份源码，编进各自的 jar
sourceSets.main { java.srcDir("../shared/yaml/src") }

repositories {
    maven("https://mvn.lumine.io/repository/maven-public/")
    maven("https://maven.enginehub.org/repo/")
    maven("https://repo1.maven.org/maven2/")
    maven("https://repo.codemc.org/repository/bentoboxworld/")
}

dependencies {
    compileOnly("dev.aurelium:auraskills-api-bukkit:${property("auraSkillsApiVersion")}")
    compileOnly("io.lumine:Mythic-Dist:${property("mythicVersion")}") {
        isTransitive = false
    }
    compileOnly("com.github.MilkBowl:VaultAPI:${property("vaultApiVersion")}") {
        isTransitive = false
    }
    compileOnly("com.intellectualsites.plotsquared:plotsquared-core:7.6.1") { isTransitive = false }
    compileOnly("world.bentobox:bentobox:3.25.0") { isTransitive = false }
    compileOnly(project(":stubs:residence"))
    compileOnly("com.google.inject:guice:7.0.0") { isTransitive = false }
    compileOnly("com.sk89q.worldedit:worldedit-core:7.3.15") { isTransitive = false }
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
    archiveBaseName.set("SG-RPG")
}

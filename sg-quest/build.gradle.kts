// SG-Quest：生存一区任务树 + 远征悬赏 + 每周地皮评选 + 每日钓鱼大赛。数据存插件目录 yml，不连数据库
version = "1.6.3"

// yml 存档的安全读写，和别的插件共用一份源码，编进各自的 jar
sourceSets.main { java.srcDir("../shared/yaml/src") }

repositories {
    maven("https://repo1.maven.org/maven2/")
    maven("https://maven.enginehub.org/repo/")
}

dependencies {
    compileOnly("com.github.MilkBowl:VaultAPI:${property("vaultApiVersion")}") { isTransitive = false }
    compileOnly("me.clip:placeholderapi:${property("placeholderApiVersion")}") { isTransitive = false }
    compileOnly("com.intellectualsites.plotsquared:plotsquared-core:7.6.1") { isTransitive = false }
    compileOnly("com.sk89q.worldedit:worldedit-core:7.3.15") { isTransitive = false }
    compileOnly("com.google.inject:guice:7.0.0") { isTransitive = false }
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
    archiveBaseName.set("SG-Quest")
}

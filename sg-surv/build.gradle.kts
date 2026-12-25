// SG-Surv：生存一区专用小功能（演武场 PVP 区域、资源世界复活、/rtp、传送点、资源世界定时重置）
version = "1.2.0"

repositories {
    maven("https://repo.essentialsx.net/releases/") { content { includeGroup("net.essentialsx") } }
}

dependencies {
    compileOnly("net.essentialsx:EssentialsX:2.21.2") { isTransitive = false }
}

// yml 存档的安全读写，和别的插件共用一份源码，编进各自的 jar
sourceSets.main { java.srcDir("../shared/yaml/src") }

tasks.processResources {
    val props = mapOf(
        "version" to project.version,
        "apiVersion" to project.property("paperApiVersion"),
    )
    inputs.properties(props)
    filesMatching("plugin.yml") { expand(props) }
}

tasks.jar {
    archiveBaseName.set("SG-Surv")
}

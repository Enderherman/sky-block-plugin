// SG-Surv：生存一区专用小功能（演武场 PVP 区域、资源世界复活、/rtp、传送点、资源世界定时重置）
version = "1.3.0"

repositories {
    maven("https://repo.essentialsx.net/releases/") { content { includeGroup("net.essentialsx") } }
}

dependencies {
    compileOnly("net.essentialsx:EssentialsX:2.21.2") { isTransitive = false }
    // 拍卖行是付费插件，编译用只有方法签名的空壳（见 stubs/zauctionhouse）
    compileOnly(project(":stubs:zauctionhouse"))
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

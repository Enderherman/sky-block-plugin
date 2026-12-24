// SG-Board：主城告示亭公告栏（租告示牌给自己的店打广告，点牌子传到店门口）
plugins {
    id("com.gradleup.shadow")
}

version = "1.0.3"

// yml 存档的安全读写，和别的插件共用一份源码，编进各自的 jar
sourceSets.main { java.srcDir("../shared/yaml/src") }

repositories {
    maven("https://repo1.maven.org/maven2/")
    maven("https://maven.enginehub.org/repo/")
}

dependencies {
    implementation(project(":sg-common"))
    // 公会地接口 GuildLandApi，运行时由 SG-Guild 提供
    compileOnly(files("../sg-guild/build/classes/java/main") { builtBy(":sg-guild:compileJava") })
    compileOnly("com.github.MilkBowl:VaultAPI:${property("vaultApiVersion")}") { isTransitive = false }
    compileOnly("me.clip:placeholderapi:${property("placeholderApiVersion")}") { isTransitive = false }
    compileOnly("com.intellectualsites.plotsquared:plotsquared-core:7.6.1") { isTransitive = false }
    compileOnly("com.google.inject:guice:7.0.0") { isTransitive = false }
    compileOnly("com.sk89q.worldedit:worldedit-core:7.3.15") { isTransitive = false }
    // Residence 是付费插件，编译用只有方法签名的空壳（见 stubs/residence）
    compileOnly(project(":stubs:residence"))
}

tasks.processResources {
    val props = mapOf(
        "version" to project.version,
        "apiVersion" to project.property("paperApiVersion"),
        "mysqlDriverVersion" to project.property("mysqlDriverVersion"),
    )
    inputs.properties(props)
    filesMatching("plugin.yml") { expand(props) }
}

tasks.shadowJar {
    archiveBaseName.set("SG-Board")
    archiveClassifier.set("")
    relocate("pw.mc1800.sg.common", "pw.mc1800.sg.board.lib.common")
    relocate("com.zaxxer.hikari", "pw.mc1800.sg.board.lib.hikari")
    dependencies {
    }
}

tasks.jar { enabled = false }
tasks.assemble { dependsOn(tasks.shadowJar) }

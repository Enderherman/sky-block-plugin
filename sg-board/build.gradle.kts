// SG-Board：主城告示亭公告栏（租告示牌给自己的店打广告，点牌子传到店门口）
plugins {
    id("com.gradleup.shadow")
}

version = "1.0.2"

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
    // Residence 没有公开的 Maven 仓库，编译时用作者网站下载的 6.0.4.2（只编译，不打包）
    compileOnly(files("libs/Residence6.0.4.2.jar"))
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

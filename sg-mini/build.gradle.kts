plugins {
    id("com.gradleup.shadow")
}

// SG-Mini：小游戏服（跑酷记录/排行、台球胜场）
version = "1.0.5"

dependencies {
    implementation(project(":sg-common"))
    compileOnly("me.clip:placeholderapi:${property("placeholderApiVersion")}") {
        isTransitive = false
    }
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
    archiveBaseName.set("SG-Mini")
    archiveClassifier.set("")
    relocate("pw.mc1800.sg.common", "pw.mc1800.sg.mini.lib.common")
    relocate("com.zaxxer.hikari", "pw.mc1800.sg.mini.lib.hikari")
}

tasks.jar { enabled = false }
tasks.assemble { dependsOn(tasks.shadowJar) }

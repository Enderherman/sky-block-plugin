plugins {
    id("com.gradleup.shadow")
}

// SG-Title：全服称号（MySQL sg_global，各区通用）
version = "1.1.0"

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
    archiveBaseName.set("SG-Title")
    archiveClassifier.set("")
    relocate("pw.mc1800.sg.common", "pw.mc1800.sg.title.lib.common")
    relocate("com.zaxxer.hikari", "pw.mc1800.sg.title.lib.hikari")
}

tasks.jar { enabled = false }
tasks.assemble { dependsOn(tasks.shadowJar) }

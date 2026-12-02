plugins {
    id("com.gradleup.shadow")
}

// 每个插件版本号独立，只发布改过的那个 jar
version = "1.0.0"

dependencies {
    implementation(project(":sg-common"))
    compileOnly("net.luckperms:api:${property("luckpermsVersion")}")
    compileOnly("com.github.MilkBowl:VaultAPI:${property("vaultApiVersion")}") {
        isTransitive = false
    }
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
    archiveBaseName.set("SG-Artifact")
    archiveClassifier.set("")
    relocate("pw.mc1800.sg.common", "pw.mc1800.sg.artifact.lib.common")
    relocate("com.zaxxer.hikari", "pw.mc1800.sg.artifact.lib.hikari")
}

tasks.jar { enabled = false }
tasks.assemble { dependsOn(tasks.shadowJar) }

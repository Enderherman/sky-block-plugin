plugins {
    id("com.gradleup.shadow")
}

// SG-Shop：系统回收（递减价 + 全服动态价）、系统商店、飞行/增益计费、新号门槛。存本区库 sg_sky1
version = "1.2.2"

repositories {
    maven("https://repo.codemc.org/repository/bentoboxworld/")
}

dependencies {
    implementation(project(":sg-common"))
    compileOnly("com.github.MilkBowl:VaultAPI:${property("vaultApiVersion")}") {
        isTransitive = false
    }
    compileOnly("world.bentobox:bentobox:3.25.0") {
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
    archiveBaseName.set("SG-Shop")
    archiveClassifier.set("")
    relocate("pw.mc1800.sg.common", "pw.mc1800.sg.shop.lib.common")
    relocate("com.zaxxer.hikari", "pw.mc1800.sg.shop.lib.hikari")
}

tasks.jar { enabled = false }
tasks.assemble { dependsOn(tasks.shadowJar) }

plugins {
    id("com.gradleup.shadow")
}

// 每个插件版本号独立，只发布改过的那个 jar
version = "1.3.0"

repositories {
    maven("https://repo.codemc.org/repository/bentoboxworld/") {
        content { includeGroup("world.bentobox") }
    }
}

dependencies {
    implementation(project(":sg-common"))
    compileOnly("dev.aurelium:auraskills-api-bukkit:${property("auraSkillsApiVersion")}")
    compileOnly("world.bentobox:bentobox:${property("bentoboxVersion")}") {
        isTransitive = false
    }
    compileOnly("net.luckperms:api:${property("luckpermsVersion")}")
    compileOnly("com.github.MilkBowl:VaultAPI:${property("vaultApiVersion")}") {
        isTransitive = false
    }
    compileOnly("me.clip:placeholderapi:${property("placeholderApiVersion")}") {
        isTransitive = false
    }
    compileOnly("com.sk89q.worldedit:worldedit-bukkit:${property("worldeditVersion")}") {
        isTransitive = false
    }
    compileOnly("com.sk89q.worldedit:worldedit-core:${property("worldeditVersion")}") {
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
    archiveBaseName.set("SG-Guild")
    archiveClassifier.set("")
    relocate("pw.mc1800.sg.common", "pw.mc1800.sg.guild.lib.common")
    relocate("com.zaxxer.hikari", "pw.mc1800.sg.guild.lib.hikari")
}

tasks.jar { enabled = false }
tasks.assemble { dependsOn(tasks.shadowJar) }

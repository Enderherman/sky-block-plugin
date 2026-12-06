// SG-Respawn：在主城等非岛屿世界死亡（没有床/重生锚）时，复活到自己的岛上
version = "1.0.1"

repositories {
    maven("https://repo.codemc.org/repository/bentoboxworld/") {
        content { includeGroup("world.bentobox") }
    }
}

dependencies {
    compileOnly("world.bentobox:bentobox:${property("bentoboxVersion")}") {
        isTransitive = false
    }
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
    archiveBaseName.set("SG-Respawn")
}

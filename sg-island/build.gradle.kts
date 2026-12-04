// SG-Island：空岛（BentoBox）自定义岛屿设置，目前有「幻翼生成」开关
version = "1.0.0"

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
    archiveBaseName.set("SG-Island")
}

// SG-Carry：给 ClickMobs（抱生物）补上空岛/公会/世界保护，并把抱起的生物名字改成中文
version = "1.0.0"

repositories {
    maven("https://repo.codemc.org/repository/bentoboxworld/")
}

dependencies {
    compileOnly("world.bentobox:bentobox:3.25.0") {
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
    archiveBaseName.set("SG-Carry")
}

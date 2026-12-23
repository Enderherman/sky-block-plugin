// SG-Carry：给 ClickMobs（抱生物）补上空岛/公会/世界保护，并把抱起的生物名字改成中文
version = "1.4.0"

repositories {
    maven("https://repo.codemc.org/repository/bentoboxworld/")
    maven("https://repo1.maven.org/maven2/")
    maven("https://maven.enginehub.org/repo/")
}

dependencies {
    compileOnly("com.intellectualsites.plotsquared:plotsquared-core:7.6.1") { isTransitive = false }
    compileOnly("com.intellectualsites.plotsquared:plotsquared-bukkit:7.6.1") { isTransitive = false }
    compileOnly("com.google.inject:guice:7.0.0") { isTransitive = false }
    compileOnly("com.sk89q.worldedit:worldedit-core:7.3.15") { isTransitive = false }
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

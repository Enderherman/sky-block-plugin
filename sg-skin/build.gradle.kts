// SG-Skin：装在 Velocity 代理上，把 LittleSkin 同名角色的皮肤交给 SkinsRestorer 显示
version = "1.0.0"

repositories {
    maven("https://repo.codemc.org/repository/maven-public/") {
        content { includeGroup("net.skinsrestorer") }
    }
}

dependencies {
    compileOnly("com.velocitypowered:velocity-api:4.3.1")
    annotationProcessor("com.velocitypowered:velocity-api:4.3.1")
    compileOnly("net.skinsrestorer:skinsrestorer-api:15.12.6")
    testImplementation("com.velocitypowered:velocity-api:4.3.1")
    testImplementation("net.skinsrestorer:skinsrestorer-api:15.12.6")
}

tasks.jar {
    archiveBaseName.set("SG-Skin")
}

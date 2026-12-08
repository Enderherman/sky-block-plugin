plugins {
    java
    id("com.gradleup.shadow") version "9.4.3" apply false
}

subprojects {
    apply(plugin = "java")

    group = "pw.mc1800.sg"

    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
        maven("https://repo.extendedclip.com/releases/")
        maven("https://maven.enginehub.org/repo/")
        maven("https://jitpack.io") {
            content { includeGroup("com.github.MilkBowl"); includeGroup("com.github.NEZNAMY") }
        }
    }

    val javaVersion = (property("javaVersion") as String).toInt()
    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion.set(JavaLanguageVersion.of(javaVersion))
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(javaVersion)
        options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-Xlint:unchecked"))
    }

    dependencies {
        "compileOnly"("io.papermc.paper:paper-api:${property("paperVersion")}")
        "testImplementation"("io.papermc.paper:paper-api:${property("paperVersion")}")
        "testImplementation"(platform("org.junit:junit-bom:5.14.4"))
        "testImplementation"("org.junit.jupiter:junit-jupiter")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }
}

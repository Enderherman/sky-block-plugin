plugins {
    `java-library`
}

// 公共库：不是插件，由各插件用 Shadow 打进自己的 jar 并 relocate。
dependencies {
    api("com.zaxxer:HikariCP:${property("hikariVersion")}") {
        exclude(group = "org.slf4j")
    }
    compileOnly("net.luckperms:api:${property("luckpermsVersion")}")
    compileOnly("com.github.MilkBowl:VaultAPI:${property("vaultApiVersion")}") {
        isTransitive = false
    }
    compileOnly("me.clip:placeholderapi:${property("placeholderApiVersion")}") {
        isTransitive = false
    }
}

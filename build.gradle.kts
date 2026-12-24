plugins {
    id("java-library")
    id("xyz.jpenilla.run-paper") version "3.2.0"
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.+")
    compileOnly("dev.theycreeper:PartyLib:1.0")
    compileOnly("net.dmulloy2:ProtocolLib:5.4.0")
    testImplementation("org.junit.jupiter:junit-jupiter:5.13.3")
    testImplementation("org.mockito:mockito-core:5.22.0")
    testImplementation("io.papermc.paper:paper-api:26.3.build.+")
    testImplementation("dev.theycreeper:PartyLib:1.0")
    testRuntimeOnly("io.papermc.paper:paper-api:26.3.build.+")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testRuntimeOnly("org.xerial:sqlite-jdbc:3.49.1.0")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks {
    test {
        useJUnitPlatform()
    }

    runServer {
        // Configure the Minecraft version for our task.
        // This is the only required configuration besides applying the plugin.
        // Your plugin's jar (or shadowJar if present) will be used automatically.
        minecraftVersion("26.3")
        jvmArgs("-Xms2G", "-Xmx2G")
    }

    processResources {
        val props = mapOf("version" to version)
        filesMatching("plugin.yml") {
            expand(props)
        }
    }
}

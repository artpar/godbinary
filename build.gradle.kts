plugins {
    java
    application
}

group = "com.god"
version = "0.1.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

repositories {
    mavenCentral()
}

dependencies {
    // Bytecode manipulation
    implementation("net.bytebuddy:byte-buddy:1.14.11")
    implementation("net.bytebuddy:byte-buddy-agent:1.14.11")

    // Decompilation
    implementation("org.vineflower:vineflower:1.10.1")

    // AST manipulation for source code transforms
    implementation("com.github.javaparser:javaparser-core:3.25.8")

    // HTTP client for LLM
    implementation("com.fasterxml.jackson.core:jackson-databind:2.16.1")
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml:2.16.1")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:2.16.1")

    // Note: Using raw HTTP client for Anthropic API (streaming support)

    // Session persistence
    implementation("org.xerial:sqlite-jdbc:3.45.1.0")

    // Logging
    implementation("org.slf4j:slf4j-api:2.0.9")
    implementation("ch.qos.logback:logback-classic:1.4.14")

    // Testing
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

application {
    mainClass.set("com.god.GodBinary")
    applicationDefaultJvmArgs = listOf(
        "-javaagent:agent/build/libs/agent.jar",
        "--add-opens=java.base/java.lang=ALL-UNNAMED"
    )
}

tasks.named<JavaExec>("run") {
    dependsOn(":agent:jar")
}

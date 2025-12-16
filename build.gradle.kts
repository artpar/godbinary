import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

plugins {
    java
    application
    id("com.github.johnrengelman.shadow") version "8.1.1"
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

// Exclude JUnit transitives that come from PDFBox
configurations.runtimeClasspath {
    exclude(group = "org.junit.jupiter")
    exclude(group = "org.junit.platform")
    exclude(group = "org.opentest4j")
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

    // HTML parsing for WebFetch tool
    implementation("org.jsoup:jsoup:1.17.2")

    // PDF text extraction for WebFetch tool
    implementation("org.apache.pdfbox:pdfbox:3.0.1")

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

// ============================================================================
// Shadow JAR Configuration - Creates single executable JAR with all dependencies
// ============================================================================

val agentProject = project(":agent")

tasks.shadowJar {
    archiveBaseName.set("godbinary")
    archiveClassifier.set("")
    archiveVersion.set("")

    dependsOn(agentProject.tasks.named("compileJava"))

    mergeServiceFiles()

    manifest {
        attributes(
            "Main-Class" to "com.god.GodBinary",
            "Premain-Class" to "com.god.agent.Agent",
            "Agent-Class" to "com.god.agent.Agent",
            "Can-Redefine-Classes" to "true",
            "Can-Retransform-Classes" to "true"
        )
    }

    // Include agent classes in main JAR
    from(agentProject.sourceSets.main.get().output)
}

// Common manifest attributes for all shadow JARs
fun ShadowJar.configureManifest() {
    manifest {
        attributes(
            "Main-Class" to "com.god.GodBinary",
            "Premain-Class" to "com.god.agent.Agent",
            "Agent-Class" to "com.god.agent.Agent",
            "Can-Redefine-Classes" to "true",
            "Can-Retransform-Classes" to "true"
        )
    }
}

// ============================================================================
// Platform-Specific Shadow JARs - Smaller builds excluding unused SQLite natives
// ============================================================================

tasks.register<ShadowJar>("shadowJarMacOS") {
    group = "distribution"
    description = "Create macOS-specific shadow JAR (~17 MB)"

    from(sourceSets.main.get().output)
    from(agentProject.sourceSets.main.get().output)
    configurations = listOf(project.configurations.runtimeClasspath.get())

    archiveBaseName.set("godbinary-macos")
    archiveClassifier.set("")
    archiveVersion.set("")

    dependsOn(agentProject.tasks.named("compileJava"))
    mergeServiceFiles()
    configureManifest()

    // Exclude non-macOS SQLite natives
    exclude("org/sqlite/native/Linux/**")
    exclude("org/sqlite/native/Linux-Android/**")
    exclude("org/sqlite/native/Linux-Musl/**")
    exclude("org/sqlite/native/Windows/**")
    exclude("org/sqlite/native/FreeBSD/**")
}

tasks.register<ShadowJar>("shadowJarLinux") {
    group = "distribution"
    description = "Create Linux-specific shadow JAR (~18 MB)"

    from(sourceSets.main.get().output)
    from(agentProject.sourceSets.main.get().output)
    configurations = listOf(project.configurations.runtimeClasspath.get())

    archiveBaseName.set("godbinary-linux")
    archiveClassifier.set("")
    archiveVersion.set("")

    dependsOn(agentProject.tasks.named("compileJava"))
    mergeServiceFiles()
    configureManifest()

    // Exclude non-Linux SQLite natives
    exclude("org/sqlite/native/Mac/**")
    exclude("org/sqlite/native/Windows/**")
    exclude("org/sqlite/native/FreeBSD/**")
    // Keep Linux, Linux-Android, Linux-Musl for compatibility
}

tasks.register<ShadowJar>("shadowJarWindows") {
    group = "distribution"
    description = "Create Windows-specific shadow JAR (~17 MB)"

    from(sourceSets.main.get().output)
    from(agentProject.sourceSets.main.get().output)
    configurations = listOf(project.configurations.runtimeClasspath.get())

    archiveBaseName.set("godbinary-windows")
    archiveClassifier.set("")
    archiveVersion.set("")

    dependsOn(agentProject.tasks.named("compileJava"))
    mergeServiceFiles()
    configureManifest()

    // Exclude non-Windows SQLite natives
    exclude("org/sqlite/native/Mac/**")
    exclude("org/sqlite/native/Linux/**")
    exclude("org/sqlite/native/Linux-Android/**")
    exclude("org/sqlite/native/Linux-Musl/**")
    exclude("org/sqlite/native/FreeBSD/**")
}

// ============================================================================
// Distribution Archives - Create distributable tar.gz and zip files
// ============================================================================

tasks.register<Tar>("distTarUniversal") {
    group = "distribution"
    description = "Create universal distribution archive (all platforms)"

    dependsOn(tasks.shadowJar)

    archiveBaseName.set("godbinary")
    archiveExtension.set("tar.gz")
    compression = Compression.GZIP
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))

    into("godbinary") {
        from(tasks.shadowJar) {
            rename { "godbinary.jar" }
        }
        from("src/dist") {
            include("godbinary")
            include("godbinary.bat")
            fileMode = 0b111101101 // 755
        }
    }
}

tasks.register<Tar>("distTarMacOS") {
    group = "distribution"
    description = "Create macOS distribution archive"

    dependsOn(tasks.named("shadowJarMacOS"))

    archiveBaseName.set("godbinary-macos")
    archiveExtension.set("tar.gz")
    compression = Compression.GZIP
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))

    into("godbinary") {
        from(tasks.named("shadowJarMacOS")) {
            rename { "godbinary.jar" }
        }
        from("src/dist") {
            include("godbinary")
            fileMode = 0b111101101 // 755
        }
    }
}

tasks.register<Tar>("distTarLinux") {
    group = "distribution"
    description = "Create Linux distribution archive"

    dependsOn(tasks.named("shadowJarLinux"))

    archiveBaseName.set("godbinary-linux")
    archiveExtension.set("tar.gz")
    compression = Compression.GZIP
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))

    into("godbinary") {
        from(tasks.named("shadowJarLinux")) {
            rename { "godbinary.jar" }
        }
        from("src/dist") {
            include("godbinary")
            fileMode = 0b111101101 // 755
        }
    }
}

tasks.register<Zip>("distZipWindows") {
    group = "distribution"
    description = "Create Windows distribution archive"

    dependsOn(tasks.named("shadowJarWindows"))

    archiveBaseName.set("godbinary-windows")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))

    into("godbinary") {
        from(tasks.named("shadowJarWindows")) {
            rename { "godbinary.jar" }
        }
        from("src/dist") {
            include("godbinary.bat")
        }
    }
}

// Convenience task to build all distributions
tasks.register("distAll") {
    group = "distribution"
    description = "Build all distribution archives"

    dependsOn("distTarUniversal", "distTarMacOS", "distTarLinux", "distZipWindows")
}

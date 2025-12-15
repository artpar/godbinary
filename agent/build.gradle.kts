plugins {
    java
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
    implementation("net.bytebuddy:byte-buddy:1.14.11")
}

tasks.jar {
    archiveBaseName.set("agent")
    archiveVersion.set("")
    manifest {
        attributes(
            "Premain-Class" to "com.god.agent.Agent",
            "Agent-Class" to "com.god.agent.Agent",
            "Can-Redefine-Classes" to "true",
            "Can-Retransform-Classes" to "true"
        )
    }
}

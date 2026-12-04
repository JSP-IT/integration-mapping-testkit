plugins {
    kotlin("jvm") version "2.5.0"
    application
}

group = "com.jsp-it.mapping"
version = "0.1.0"

repositories {
    mavenCentral()
}

dependencies {
    // Runtime dependencies (shipped). Keep this list short; see docs/licensing.md.
    implementation("com.fasterxml.jackson.core:jackson-databind:2.23.0")

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    jvmToolchain(17)
    explicitApi()
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

application {
    mainClass.set("com.jspit.mapping.cli.MainKt")
    applicationName = "mapping-testkit"
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.jar {
    manifest {
        attributes(
            "Implementation-Title" to "Integration Mapping Testkit",
            "Implementation-Version" to project.version,
        )
    }
    from("LICENSE", "NOTICE")
}

distributions {
    main {
        contents {
            from("LICENSE", "NOTICE", "THIRD-PARTY-NOTICES.md", "README.md")
        }
    }
}

tasks.named<JavaExec>("run") {
    workingDir = rootDir
}

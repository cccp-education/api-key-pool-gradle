plugins {
    `java-library`
    `maven-publish`
    id("org.jetbrains.kotlin.jvm")
    id("education.cccp.build.publishing")
    // LINT-ADOPT-13 (S-336) — static analysis gate (ktlint in `check`).
    id("education.cccp.build.lint")
    // CNV-21-4 — frozen quality convention (explicit API, ABI, locking).
    id("education.cccp.build.quality")
    // CNV-HYG-3 — engineering hygiene convention resolved from the conventions
    // source tree (see `settings.gradle.kts` source substitution).
    id("education.cccp.build.hygiene")
}

// CNV-HYG-3 — `api-key-pool-plugin/` is the Gradle build directory while the git
// repository root holds `.github/` and `CHANGELOG.md`.
hygieneConventions {
    actionsPinned {
        enabled = true
        rootDir = rootProject.projectDir.parentFile
    }
    changelog {
        enabled = true
        file = "../CHANGELOG.md"
    }
    evals {
        enabled = true
    }
}

group = "education.cccp"
version = "0.0.2"
kotlin.jvmToolchain(25)

dependencies {
    implementation(kotlin("stdlib-jdk8"))

    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.slf4j.api)
    testRuntimeOnly(libs.logback.classic)
    testImplementation(libs.assertj)
}

tasks.withType<Test> {
    useJUnitPlatform()
}

publishingConventions {
    publicationType = "LIBRARY"
    // Sonatype 130791 — the POM url/scm must point to the exact public
    // repository, never to the organization root (classified "unreachable_repo").
    website = "https://github.com/cccp-education/api-key-pool-gradle"
    vcsUrl = "https://github.com/cccp-education/api-key-pool-gradle.git"
    pomName = "ApiKeyPool"
    pomDescription = "N0 shared library — LLM API key pool with rotation, quota tracking, and audit logging."
}

java {
    withJavadocJar()
    withSourcesJar()
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
        }
    }
    repositories {
        mavenCentral()
    }
}

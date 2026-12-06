// Classpath du plugin Spring Boot (pas l'application) : commons-compress y tire commons-lang3 3.16.0,
// signalé par Dependabot (faille corrigée en 3.18.0). À retirer quand le plugin le rattrape.
buildscript {
    dependencies {
        constraints {
            classpath("org.apache.commons:commons-lang3:3.22.0") {
                because("CVE corrigée en 3.18.0 (alerte Dependabot)")
            }
        }
    }
}

plugins {
    java
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "fr.tlne"
version = file("VERSION").readText().trim()

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

// Correctifs plus récents que ceux gérés par Spring Boot 4.2.0, même version majeure et mineure.
// À retirer quand le BOM de Spring Boot les rattrape.
extra["postgresql.version"] = "42.7.15"
extra["hibernate.version"] = "7.4.17.Final"
extra["tomcat.version"] = "11.0.29"

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-session-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    // Import éditorial : validation du schéma JSON normatif (2020-12), Markdown → HTML assaini.
    implementation("com.networknt:json-schema-validator:3.0.9")
    implementation("org.commonmark:commonmark:0.33.0")
    implementation("com.googlecode.owasp-java-html-sanitizer:owasp-java-html-sanitizer:20261110.1")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile> {
    options.compilerArgs.add("-Xlint:deprecation")
}

tasks.withType<Test> {
    useJUnitPlatform()
}

tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar") {
    archiveFileName = "terre-lointaine-api.jar"
}

tasks.named<Jar>("jar") {
    enabled = false
}

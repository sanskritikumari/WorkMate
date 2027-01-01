// Code shared by the Android app and the Spring Boot server: domain models, business rules and the
// JSON wire format. Pure Kotlin/JVM (java.time + kotlinx.serialization), so both sides apply exactly
// the same leave, attendance, regularization and expense policies.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
    `java-test-fixtures`
    jacoco
}

kotlin { jvmToolchain(17) }

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    testImplementation("junit:junit:4.13.2")
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports { xml.required.set(true); html.required.set(true) }
}

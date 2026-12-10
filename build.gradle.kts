plugins {
    id("com.android.application") version "8.5.2" apply false
    id("com.android.test") version "8.5.2" apply false
    id("androidx.baselineprofile") version "1.2.4" apply false
    id("io.github.takahirom.roborazzi") version "1.26.0" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
    id("org.jetbrains.kotlin.jvm") version "1.9.24" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "1.9.24" apply false
    id("com.google.devtools.ksp") version "1.9.24-1.0.20" apply false
    id("com.google.dagger.hilt.android") version "2.51.1" apply false
    id("androidx.room") version "2.6.1" apply false
    id("io.gitlab.arturbosch.detekt") version "1.23.6"
    id("org.jetbrains.kotlin.plugin.spring") version "1.9.24" apply false
    id("org.jetbrains.kotlin.plugin.jpa") version "1.9.24" apply false
    id("org.springframework.boot") version "3.3.5" apply false
    id("io.spring.dependency-management") version "1.1.6" apply false
}

// Static analysis for every module, run in CI as its own job: ./gradlew detekt
detekt {
    buildUponDefaultConfig = true
    config.setFrom("$rootDir/config/detekt/detekt.yml")
    source.setFrom(
        "app/src/main/java", "app/src/mock/java", "app/src/live/java",
        "shared/src/main/kotlin", "server/src/main/kotlin"
    )
    parallel = true
}

dependencies {
    detektPlugins("io.gitlab.arturbosch.detekt:detekt-formatting:1.23.6")
}

tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    reports { html.required.set(true); xml.required.set(true); sarif.required.set(true); txt.required.set(true) }
}

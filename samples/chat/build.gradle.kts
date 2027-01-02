plugins {
    java
    alias(libs.plugins.spring.boot)
}

description = "A chat application on the piji starter: stored conversations, streamed replies and abort."

val javaVersion = libs.versions.java.get().toInt()

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(javaVersion)
    }
}

dependencies {
    // Enforced, to run with the versions a Maven application gets from Spring Boot.
    implementation(enforcedPlatform(libs.spring.boot.dependencies))
    implementation(project(":piji-spring-boot-starter"))
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.jdbc)
    runtimeOnly(libs.h2)
    compileOnly(libs.jspecify)

    testImplementation(libs.spring.boot.starter.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<JavaCompile>().configureEach {
    options.release = javaVersion
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all,-processing", "-Werror"))
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

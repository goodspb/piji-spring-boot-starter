plugins {
    `java-library`
    `maven-publish`
}

group = "com.goodspb"
description = "Spring Boot starter for piji: configures a model, an LLM client and an agent factory."

val javaVersion = libs.versions.java.get().toInt()

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(javaVersion)
    }
    withSourcesJar()
    withJavadocJar()
}

dependencies {
    // Brings piji-agent and piji-ai.
    api(libs.piji.session)
    api(libs.spring.boot.starter)
    compileOnly(libs.jspecify)
    annotationProcessor(libs.spring.boot.configuration.processor)

    // Enforced, so tests run with the versions a Maven application gets from Spring Boot. Its Jackson is older
    // than the one piji is built with.
    testImplementation(enforcedPlatform(libs.spring.boot.dependencies))
    testImplementation(libs.spring.boot.starter.test)
    testCompileOnly(libs.jspecify)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<JavaCompile>().configureEach {
    options.release = javaVersion
    options.encoding = "UTF-8"
    // Without -processing: javac warns about every annotation the configuration processor does not claim.
    options.compilerArgs.addAll(listOf("-Xlint:all,-processing", "-Werror"))
}

tasks.compileJava {
    options.compilerArgs.add("-Xdoclint:all/protected")
}

tasks.javadoc {
    (options as StandardJavadocDocletOptions).apply {
        encoding = "UTF-8"
        addBooleanOption("Xwerror", true)
        addBooleanOption("Xdoclint:all", true)
    }
}

tasks.test {
    useJUnitPlatform()
    // Tests check that piji.api-key wins over this, and call a server on the loopback address.
    environment("ANTHROPIC_API_KEY", "key-from-env")
    environment("NO_PROXY", "127.0.0.1")
    environment("no_proxy", "127.0.0.1")
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.check {
    dependsOn(tasks.javadoc)
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            pom {
                name = project.name
                description = project.description
                url = "https://github.com/goodspb/piji-spring-boot-starter"
                inceptionYear = "2026"
                licenses {
                    license {
                        name = "MIT License"
                        url = "https://opensource.org/licenses/MIT"
                    }
                }
                developers {
                    developer {
                        id = "goodspb"
                        name = "goodspb"
                        url = "https://github.com/goodspb"
                    }
                }
                scm {
                    connection = "scm:git:https://github.com/goodspb/piji-spring-boot-starter.git"
                    developerConnection = "scm:git:ssh://git@github.com/goodspb/piji-spring-boot-starter.git"
                    url = "https://github.com/goodspb/piji-spring-boot-starter"
                }
            }
        }
    }
    repositories {
        // JReleaser signs what lands here and uploads it to Maven Central.
        maven {
            name = "staging"
            url = rootProject.layout.buildDirectory.dir("staging-deploy").get().asFile.toURI()
        }
    }
}

plugins {
  java
  `jvm-test-suite`
  jacoco
  id("org.springframework.boot") version "4.2.0"
  id("io.spring.dependency-management") version "1.1.7"
  id("org.sonarqube") version "7.6.0.18749"
  id("com.diffplug.spotless") version "8.12.0"
}

group = "com.budget.buddy"
description = "API for Budget Buddy App"

spotless {
  java {
    importOrder()
    removeUnusedImports()
    shortenFullyQualifiedTypes()
    googleJavaFormat()
  }
}

java {
  toolchain {
    languageVersion = JavaLanguageVersion.of(25)
  }
}

repositories {
  mavenCentral()
  maven {
    name = "GitHubPackages"
    url = uri("https://maven.pkg.github.com/budget-buddy-org/budget-buddy-contracts")
    // Dependabot authenticates through its proxy. Null credentials stop Gradle before HTTP.
    val actor = providers.gradleProperty("gpr.user").orElse(providers.environmentVariable("GITHUB_ACTOR")).orNull
    val token = providers.gradleProperty("gpr.key").orElse(providers.environmentVariable("GITHUB_TOKEN")).orNull
    if (!actor.isNullOrBlank() && !token.isNullOrBlank()) {
      credentials {
        username = actor
        password = token
      }
    }
  }
}

dependencies {
  val mapstructVersion = "1.6.3"
  val lombokMapstructBindingVersion = "0.2.0"
  val budgetBuddyContractsVersion = "7.0.2"

  implementation("com.budgetbuddy:budget-buddy-contracts:${budgetBuddyContractsVersion}")
  implementation("org.springframework.boot:spring-boot-starter-webmvc")
  implementation("org.springframework.boot:spring-boot-starter-security")
  implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
  implementation("org.springframework.boot:spring-boot-starter-data-jdbc")
  implementation("org.springframework.boot:spring-boot-starter-validation")
  implementation("org.springframework.boot:spring-boot-starter-actuator")
  implementation("org.springframework.boot:spring-boot-starter-cache")
  implementation("org.springframework.boot:spring-boot-starter-liquibase")
  implementation("com.github.ben-manes.caffeine:caffeine")
  implementation("org.mapstruct:mapstruct:${mapstructVersion}")
  implementation("org.jspecify:jspecify")

  runtimeOnly("org.postgresql:postgresql")

  developmentOnly("org.springframework.boot:spring-boot-devtools")
  developmentOnly("org.springframework.boot:spring-boot-docker-compose")

  annotationProcessor("org.projectlombok:lombok-mapstruct-binding:${lombokMapstructBindingVersion}")
  annotationProcessor("org.mapstruct:mapstruct-processor:${mapstructVersion}")
  annotationProcessor("org.projectlombok:lombok")
  annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

  testImplementation("org.springframework.boot:spring-boot-starter-test")
  testRuntimeOnly("org.junit.platform:junit-platform-launcher")

}

dependencyLocking {
  lockAllConfigurations()
}

@Suppress("UnstableApiUsage")
testing {
  suites {
    getByName<JvmTestSuite>("test") {
      useJUnitJupiter()
    }

    register<JvmTestSuite>("integrationTest") {
      useJUnitJupiter()
      dependencies {
        implementation(project())
        implementation("org.springframework.boot:spring-boot-starter-liquibase-test")
        implementation("org.springframework.boot:spring-boot-starter-data-jdbc-test")
        implementation("org.springframework.boot:spring-boot-starter-webmvc-test")
        implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server-test")
        implementation("org.springframework.boot:spring-boot-starter-security-test")
        implementation("org.springframework.boot:spring-boot-testcontainers")
        implementation("org.testcontainers:testcontainers-junit-jupiter")
        implementation("org.testcontainers:testcontainers-postgresql")
      }

      targets {
        all {
          testTask.configure {
            shouldRunAfter(tasks.named("test"))
          }
        }
      }
    }
  }
}

configurations {
  compileOnly {
    extendsFrom(configurations.annotationProcessor.get())
  }
  testCompileOnly {
    extendsFrom(configurations.compileOnly.get())
  }
  testAnnotationProcessor {
    extendsFrom(configurations.annotationProcessor.get())
  }
  named("integrationTestImplementation") {
    extendsFrom(configurations.testImplementation.get())
  }
  named("integrationTestCompileOnly") {
    extendsFrom(configurations.testCompileOnly.get())
  }
  named("integrationTestAnnotationProcessor") {
    extendsFrom(configurations.testAnnotationProcessor.get())
  }
}

tasks.named<Test>("test") {
  finalizedBy(tasks.jacocoTestReport)
}

tasks.named<Test>("integrationTest") {
  finalizedBy(tasks.jacocoTestReport)
}

@Suppress("UnstableApiUsage")
tasks.named("check") {
  dependsOn(testing.suites.named("test"))
  dependsOn(testing.suites.named("integrationTest"))
}

tasks.jacocoTestReport {
  dependsOn(tasks.test)
  reports {
    xml.required = true
  }
  executionData(fileTree(layout.buildDirectory).include("jacoco/*.exec"))
  classDirectories.setFrom(files(classDirectories.files.map {
    fileTree(it).matching {
      exclude("**/generated/**", "**/Application.class")
    }
  }))
}

sonar {
  properties {
    property("sonar.projectKey", "budget-buddy-org_budget-buddy-api")
    property("sonar.organization", "budget-buddy-org")
    property("sonar.host.url", "https://sonarcloud.io")
  }
}

@Suppress("UnstableApiUsage")
tasks.sonar {
  dependsOn(tasks.jacocoTestReport)
  dependsOn(testing.suites.named("integrationTest"))
}

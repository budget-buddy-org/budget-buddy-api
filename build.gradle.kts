plugins {
  id("com.budget.buddy.spring-service") version "1.2.0"
}

description = "API for Budget Buddy App"

dependencies {
  val contractsVersion = "9.0.0"
  val mapstructVersion = "1.6.3"
  val lombokMapstructBindingVersion = "0.2.0"

  implementation("com.budget.buddy:budget-buddy-contracts:$contractsVersion")
  implementation("org.springframework.boot:spring-boot-starter-data-jdbc")
  implementation("org.springframework.boot:spring-boot-starter-cache")
  implementation("org.springframework.boot:spring-boot-starter-liquibase")
  implementation("com.github.ben-manes.caffeine:caffeine")
  implementation("org.mapstruct:mapstruct:$mapstructVersion")
  runtimeOnly("org.postgresql:postgresql")

  developmentOnly("org.springframework.boot:spring-boot-devtools")
  developmentOnly("org.springframework.boot:spring-boot-docker-compose")

  compileOnly("org.projectlombok:lombok")
  annotationProcessor("org.projectlombok:lombok")
  annotationProcessor("org.projectlombok:lombok-mapstruct-binding:$lombokMapstructBindingVersion")
  annotationProcessor("org.mapstruct:mapstruct-processor:$mapstructVersion")
  testCompileOnly("org.projectlombok:lombok")
  testAnnotationProcessor("org.projectlombok:lombok")

  integrationTestImplementation("org.springframework.boot:spring-boot-starter-liquibase-test")
  integrationTestImplementation("org.springframework.boot:spring-boot-starter-data-jdbc-test")
  integrationTestImplementation("org.springframework.boot:spring-boot-testcontainers")
  integrationTestImplementation("org.testcontainers:testcontainers-junit-jupiter")
  integrationTestImplementation("org.testcontainers:testcontainers-postgresql")
}

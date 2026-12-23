pluginManagement {
  repositories {
    exclusiveContent {
      forRepository {
        maven {
          url = uri("https://maven.pkg.github.com/budget-buddy-org/budget-buddy-gradle-conventions")
          // Dependabot supplies authentication through its registry proxy.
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
      filter {
        includeGroup("com.budget.buddy.spring-service")
        includeGroup("com.budget.buddy")
      }
    }
    gradlePluginPortal()
    mavenCentral()
  }
}

rootProject.name = "budget-buddy-api"

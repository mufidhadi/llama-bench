pluginManagement {
  repositories {
    gradlePluginPortal()
    google()
    mavenCentral()
  }
}
dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
  }
}
rootProject.name = "kotlin-bench"
include(":app")
// llama.kt wired via libs/llama.kt submodule (see README). Uncomment after bootstrap:
// include(":llama-kt")
// project(":llama-kt").projectDir = file("libs/llama.kt/llama-kt")

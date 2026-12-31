dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}

rootProject.name = "piji-spring-boot"

include("piji-spring-boot-starter")
include("samples:chat")

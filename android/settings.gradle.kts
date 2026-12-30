pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Hamrah"
include(":app")
include(":core:common")
include(":core:session")
include(":core:network")
include(":core:database")
include(":core:designsystem")
include(":feature:auth")
include(":feature:profile")
include(":feature:settings")
include(":feature:home")
include(":feature:restaurant")
include(":feature:food")
include(":feature:search")
include(":feature:cart")
include(":feature:wallet")
include(":feature:notification")
include(":feature:ride")

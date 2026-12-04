pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "CatTalkAI"

include(":app")

include(":core:common")
include(":core:model")
include(":core:designsystem")
include(":core:audio")
include(":core:database")
include(":core:datastore")
include(":core:ai")

include(":domain")
include(":data")

include(":feature:home")
include(":feature:translator")
include(":feature:conversation")
include(":feature:catprofile")
include(":feature:soundlibrary")
include(":feature:settings")
include(":feature:subscription")

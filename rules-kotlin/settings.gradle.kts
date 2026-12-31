pluginManagement {
    repositories {
        mavenLocal()
        mavenCentral()
        maven("https://reposilite.astrainteractive.ru/releases") {
            content { includeGroupAndSubgroups("ru.astrainteractive") }
        }
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenLocal()
        google()
        mavenCentral()
        maven("https://reposilite.astrainteractive.ru/releases") {
            content { includeGroupAndSubgroups("ru.astrainteractive") }
        }
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "rules-kotlin"

include(":core")

include(":detekt")

include(":gradle-plugin")

include(":konsist")

include(":structure")

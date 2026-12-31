pluginManagement {
    repositories {
        mavenLocal()
        mavenCentral()
        maven("https://reposilite.astrainteractive.ru/releases") {
            content { includeGroupAndSubgroups("ru.astrainteractive") }
        }
        gradlePluginPortal()
    }
    plugins {
        id("org.jetbrains.kotlin.jvm") version System.getProperty("klibsKotlinVersion")
        id("ru.astrainteractive.klibs.rules.gradle.linter") version System.getProperty("klibsRulesVersion")
    }
}

dependencyResolutionManagement {
    repositories {
        mavenLocal()
        mavenCentral()
        maven("https://reposilite.astrainteractive.ru/releases") {
            content { includeGroupAndSubgroups("ru.astrainteractive") }
        }
    }
}

rootProject.name = "rules-architecture-self-check"

include(":core")
include(":detekt")
include(":gradle-plugin")
include(":konsist")
include(":structure")

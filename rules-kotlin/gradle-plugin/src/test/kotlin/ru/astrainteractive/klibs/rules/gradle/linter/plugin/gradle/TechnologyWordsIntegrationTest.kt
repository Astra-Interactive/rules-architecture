@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.gradle.linter.plugin.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.gradle.fixture.IsolatedProjectsBuild
import java.io.File

class TechnologyWordsIntegrationTest {
    @Test
    fun GIVEN_project_word_and_library_WHEN_architecture_checked_THEN_only_the_project_word_makes_an_import_platform(
        @TempDir
        rootDirectory: File
    ) {
        val moduleScript = """
            plugins {
                `java-library`
                id("ru.astrainteractive.klibs.rules.gradle.linter")
            }

            linter {
                technologyWords.add("mongodb")
            }

            dependencies {
                implementation("com.charleskorn.kaml:kaml:0.104.0")
            }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript("")
            .withModule(name = "modules:jail", buildScript = moduleScript)
            .withSourceFile("modules/jail/README.md", "Jails players for a sentence and frees them when it ends.")
            .withSourceFile(
                "modules/jail/src/main/kotlin/com/example/jail/jail/model/JailConfiguration.kt",
                """
                package com.example.jail.jail.model

                import com.charleskorn.kaml.YamlComment
                import com.mongodb.client.MongoClient

                class JailConfiguration
                """.trimIndent()
            )
            .withSourceFile(
                "modules/jail/src/main/kotlin/com/example/jail/jail/kaml/KamlJailFormat.kt",
                """
                package com.example.jail.jail.kaml

                internal class KamlJailFormat
                """.trimIndent()
            )

        val output = build.run(":modules:jail:architectureCheck").output

        val findings = build.file("modules/jail/build/reports/architecture/violations.txt").readLines()
        assertEquals(
            1,
            findings.size,
            output
        )
        assertEquals(
            listOf("com.mongodb.client.MongoClient"),
            PLATFORM_FINDING.findAll(findings.single()).map { match -> match.groupValues[1] }.toList(),
            output
        )
    }

    private companion object {
        val PLATFORM_FINDING = Regex("""([\w.]+) is a platform type""")
    }
}

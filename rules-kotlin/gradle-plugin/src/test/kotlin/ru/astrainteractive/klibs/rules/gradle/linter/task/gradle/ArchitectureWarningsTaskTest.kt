@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.gradle.linter.task.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.gradle.fixture.IsolatedProjectsBuild
import java.io.File
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ArchitectureWarningsTaskTest {
    private fun jailBuild(rootDirectory: File, linterScript: String): IsolatedProjectsBuild {
        return IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript("")
            .withModule(name = "modules:jail", buildScript = MODULE_SCRIPT + "\n" + linterScript)
            .withSourceFile("modules/jail/README.md", "Jails players for a sentence and frees them when it ends.")
    }

    private fun IsolatedProjectsBuild.withPlatformImport(): IsolatedProjectsBuild {
        return withSourceFile(WARNING_FILE, WARNING_SOURCE)
    }

    private fun IsolatedProjectsBuild.withLooseFile(): IsolatedProjectsBuild {
        return withSourceFile(
            "modules/jail/src/main/kotlin/com/example/jail/LooseCell.kt",
            """
                package com.example.jail

                class LooseCell
            """.trimIndent()
        )
    }

    @Test
    fun GIVEN_warning_only_WHEN_checked_twice_THEN_passes_and_shows_it_even_when_up_to_date(
        @TempDir
        rootDirectory: File
    ) {
        val build = jailBuild(rootDirectory, linterScript = "").withPlatformImport()

        val first = build.run(CHECK_TASK)
        val second = build.run(CHECK_TASK)

        assertEquals(TaskOutcome.SUCCESS, first.task(CHECK_TASK)?.outcome)
        assertEquals(TaskOutcome.UP_TO_DATE, second.task(CHECK_TASK)?.outcome)
        listOf(first.output, second.output).forEach { output ->
            assertContains(output, "1 warning(s) in :modules:jail, they do not fail the build:")
            assertContains(output, WARNING_TEXT)
            assertContains(output, "[PlatformImport]")
        }
        val report = build.file(REPORT_FILE).readLines()
        assertEquals(1, report.size, report.toString())
        assertContains(report.single(), "WARNING $WARNING_TEXT")
    }

    @Test
    fun GIVEN_warning_next_to_an_error_WHEN_checked_THEN_fails_for_the_error_and_shows_both(
        @TempDir
        rootDirectory: File
    ) {
        val build = jailBuild(rootDirectory, linterScript = "").withPlatformImport().withLooseFile()

        val output = build.runAndFail(CHECK_TASK).output

        assertContains(output, "Architecture check found 1 violation(s) in :modules:jail:")
        assertContains(output, ERROR_TEXT)
        assertContains(output, "1 warning(s) in :modules:jail, they do not fail the build:")
        assertContains(output, WARNING_TEXT)
        val report = build.file(REPORT_FILE).readText()
        assertContains(report, "WARNING $WARNING_TEXT")
        assertContains(report, ERROR_TEXT)
        assertFalse(report.contains("WARNING $ERROR_TEXT"), report)
    }

    @Test
    fun GIVEN_error_only_WHEN_checked_THEN_fails_without_a_warning(
        @TempDir
        rootDirectory: File
    ) {
        val build = jailBuild(rootDirectory, linterScript = "").withLooseFile()

        val output = build.runAndFail(CHECK_TASK).output

        assertContains(output, "Architecture check found 1 violation(s) in :modules:jail:")
        assertContains(output, ERROR_TEXT)
        assertFalse(output.contains("warning(s) in"), output)
        assertFalse(build.file(REPORT_FILE).readText().contains("WARNING"), output)
    }

    @Test
    fun GIVEN_suppressed_warning_WHEN_checked_THEN_does_not_show_it(
        @TempDir
        rootDirectory: File
    ) {
        val suppressed = listOf("""@file:Suppress("PlatformImport")""", "", WARNING_SOURCE)
            .joinToString(separator = "\n")
        val build = jailBuild(rootDirectory, linterScript = "")
            .withSourceFile(WARNING_FILE, suppressed)

        val output = build.run(CHECK_TASK).output

        assertFalse(output.contains("warning(s) in"), output)
        assertEquals("", build.file(REPORT_FILE).readText())
    }

    @Test
    fun GIVEN_disabled_warning_rule_WHEN_checked_THEN_does_not_show_it(
        @TempDir
        rootDirectory: File
    ) {
        val linterScript = """
            linter {
                unit(
                    ru.astrainteractive.klibs.rules.core.unit.model.UnitRole.Impl(
                        checks = ru.astrainteractive.klibs.rules.core.unit.model.Checks(
                            disabled = mapOf(
                                ru.astrainteractive.klibs.rules.core.unit.model.RuleId.PLATFORM_IMPORT to "fixture"
                            )
                        )
                    )
                )
            }
        """.trimIndent()
        val build = jailBuild(rootDirectory, linterScript).withPlatformImport()

        val output = build.run(CHECK_TASK).output

        assertFalse(output.contains("warning(s) in"), output)
        assertEquals("", build.file(REPORT_FILE).readText())
    }

    @Test
    fun GIVEN_warning_next_to_an_error_WHEN_baseline_written_THEN_accepts_the_error_and_keeps_showing_the_warning(
        @TempDir
        rootDirectory: File
    ) {
        val build = jailBuild(rootDirectory, linterScript = "").withPlatformImport().withLooseFile()
        build.run(":modules:jail:architectureBaseline")

        val output = build.run(CHECK_TASK).output

        assertEquals(
            listOf("KindShape\tsrc/main/kotlin/com/example/jail/LooseCell.kt\tLooseCell"),
            build.file("modules/jail/architecture-baseline.txt").readLines()
        )
        assertContains(output, WARNING_TEXT)
    }

    private companion object {
        const val CHECK_TASK = ":modules:jail:architectureCheck"
        const val REPORT_FILE = "modules/jail/build/reports/architecture/violations.txt"
        const val WARNING_FILE = "modules/jail/src/main/kotlin/com/example/jail/jail/model/Cell.kt"
        const val WARNING_TEXT =
            "src/main/kotlin/com/example/jail/jail/model/Cell.kt: org.bukkit.Location is a platform type"
        const val ERROR_TEXT = "src/main/kotlin/com/example/jail/LooseCell.kt: Move LooseCell into a kind package"

        val MODULE_SCRIPT = """
            plugins {
                `java-library`
                id("ru.astrainteractive.klibs.rules.gradle.linter")
            }
        """.trimIndent()

        val WARNING_SOURCE = """
            package com.example.jail.jail.model

            import org.bukkit.Location

            class Cell
        """.trimIndent()
    }
}

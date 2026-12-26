@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.declaration.detekt

import dev.detekt.api.Config
import dev.detekt.test.lint
import dev.detekt.test.utils.compileForTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertEquals

internal class UtilComplexityTest {
    private val rule = UtilComplexity(Config.empty)

    private fun lineStatements(count: Int): String {
        val assignments = (1 until count).joinToString(separator = "\n") { index ->
            "    val a$index = $index"
        }
        return "$assignments\n    return a${count - 1}"
    }

    @Test
    fun GIVEN_function_with_36_lines_in_util_WHEN_linted_THEN_reports_violation() {
        val code = """
            package x.order.util

            fun compute(): Int {
            ${lineStatements(36)}
            }
        """.trimIndent()

        val findings = rule.lint(code)

        assertEquals(1, findings.size)
        assertEquals(
            "Move 'compute' out of util: complex or branching logic (>35 lines or >6 branches) " +
                "belongs in a role class (policy/, strategy/, pipeline/, codec/) rather than " +
                "util/ (patterns.md, arch-domain.md).",
            findings.first().message
        )
    }

    @Test
    fun GIVEN_when_with_4_non_trivial_arms_WHEN_linted_THEN_reports_violation() {
        val code = """
            package util

            fun decide(x: Int): Int {
                return when (x) {
                    1 -> {
                        val a = 1
                        val b = 2
                        a + b
                    }
                    2 -> {
                        if (x > 0) 1 else 0
                    }
                    3 -> {
                        for (i in 1..2) {
                            println(i)
                        }
                        0
                    }
                    4 -> {
                        try {
                            1
                        } catch (e: Exception) {
                            0
                        }
                    }
                    else -> 0
                }
            }
        """.trimIndent()

        val findings = rule.lint(code)

        assertEquals(1, findings.size)
        assertEquals(
            "Move 'decide' out of util: complex or branching logic (>35 lines or >6 branches) " +
                "belongs in a role class (policy/, strategy/, pipeline/, codec/) rather than " +
                "util/ (patterns.md, arch-domain.md).",
            findings.first().message
        )
    }

    @Test
    fun GIVEN_total_branch_count_exceeding_six_WHEN_linted_THEN_reports_violation() {
        val loopBranches = """
            package util

            fun checkBranches(a: Boolean, b: Boolean, c: Boolean): Int {
                if (a && b) {
                    for (i in 1..2) {
                        while (false) {
                            do {
                                if (c) return 1
                            } while (false)
                        }
                    }
                } else if (b || c) {
                    return 2
                }
                return 0
            }
        """.trimIndent()
        val combinedWhenAndIf = """
            package util

            fun checkWhenBranches(x: Int, a: Boolean, b: Boolean): Int {
                if (a && b) return 1
                if (a || b) return 2
                return when (x) {
                    1 -> {
                        val v1 = 1
                        v1
                    }
                    2 -> {
                        val v2 = 2
                        v2
                    }
                    3 -> {
                        val v3 = 3
                        v3
                    }
                    else -> 0
                }
            }
        """.trimIndent()

        assertEquals(1, rule.lint(loopBranches).size)
        assertEquals(1, rule.lint(combinedWhenAndIf).size)
    }

    @Test
    fun GIVEN_function_exceeding_all_thresholds_WHEN_linted_THEN_reports_single_finding() {
        val code = """
            package util

            fun massive(x: Int): Int {
            ${lineStatements(36)}
                return when (x) {
                    1 -> if (true) 1 else 2
                    2 -> {
                        for (i in 1..2) {}
                        3
                    }
                    3 -> {
                        while (false) {}
                        4
                    }
                    else -> {
                        try {
                            5
                        } catch (e: Exception) {
                            6
                        }
                    }
                }
            }
        """.trimIndent()

        assertEquals(1, rule.lint(code).size)
    }

    @Test
    fun GIVEN_compliant_35_lines_with_comments_blanks_and_strings_WHEN_linted_THEN_reports_nothing() {
        val code = """
            package util

            fun compliant(): Int {
                // single line comment

                /* multi-line
                 * block comment
                 * that adds lines
                 */
                val url = "https://example.com/*not-comment*/" // inline comment
            ${lineStatements(34)}
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_compliant_pure_lookup_when_WHEN_linted_THEN_reports_nothing() {
        val code = """
            package util

            fun lookup(x: Int): String {
                return when (x) {
                    1 -> "one"
                    2 -> "two"
                    3 -> "three"
                    4 -> "four"
                    5 -> "five"
                    6 -> "six"
                    7 -> "seven"
                    8 -> {
                        format("eight")
                    }
                    else -> "unknown"
                }
            }

            fun format(s: String): String = s
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_boundary_when_and_six_branches_WHEN_linted_THEN_reports_nothing() {
        val code = """
            package util

            fun boundary(x: Int, a: Boolean, b: Boolean, c: Boolean): Int {
                if (a && b) return 1
                if (c) return 2
                return when (x) {
                    1 -> {
                        val i = 1
                        i
                    }
                    2 -> {
                        val j = 2
                        j
                    }
                    3 -> {
                        val k = 3
                        k
                    }
                    else -> 0
                }
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_extension_actual_expect_and_local_functions_WHEN_linted_THEN_reports_only_non_local_bodies() {
        val code = """
            package util

            class Order

            fun Order.computeDiscount(): Int {
                fun localHelper(): Int {
            ${lineStatements(36)}
                }
                return localHelper()
            }

            expect fun computeExpect(): Int

            actual fun computeExpect(): Int {
            ${lineStatements(36)}
            }
        """.trimIndent()

        assertEquals(2, rule.lint(code).size)
    }

    @Test
    fun GIVEN_expression_body_functions_WHEN_linted_THEN_reports_only_complex_one() {
        val code = """
            package util

            fun classify(x: Int): Int = when (x) {
                1 -> if (x > 0) 1 else 0
                2 -> {
                    for (i in 1..2) {}
                    0
                }
                3 -> {
                    while (false) {}
                    0
                }
                4 -> {
                    try {
                        1
                    } catch (e: Exception) {
                        0
                    }
                }
                else -> 0
            }

            fun simpleLookup(x: Int): Int = when (x) {
                1 -> 1
                2 -> 2
                else -> 0
            }
        """.trimIndent()

        assertEquals(1, rule.lint(code).size)
    }

    @Test
    fun GIVEN_files_outside_util_package_WHEN_linted_THEN_reports_nothing() {
        val packages = listOf("x.order.policy", "x.order.usecase", "x.util.policy")

        packages.forEach { packageName ->
            val code = """
                package $packageName

                fun complex(): Int {
                ${lineStatements(36)}
                }
            """.trimIndent()
            assertEquals(0, rule.lint(code).size, packageName)
        }
    }

    @Test
    fun GIVEN_test_source_sets_WHEN_linted_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val paths = listOf(
            "src/test/kotlin/x/order/util/OrderExt.kt",
            "src/testFixtures/kotlin/x/order/util/FixtureExt.kt",
            "src/commonTest/kotlin/x/order/util/CommonExt.kt"
        )

        paths.forEach { relativePath ->
            val file = File(directory, relativePath)
            file.parentFile.mkdirs()
            val code = """
                package x.order.util

                fun complex(): Int {
                ${lineStatements(36)}
                }
            """.trimIndent()
            file.writeText(code)
            assertEquals(0, rule.lint(compileForTest(file.toPath())).size, relativePath)
        }
    }
}

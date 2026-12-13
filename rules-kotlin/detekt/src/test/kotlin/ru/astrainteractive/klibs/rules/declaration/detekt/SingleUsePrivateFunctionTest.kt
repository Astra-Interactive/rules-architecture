@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.declaration.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.core.config.YamlConfig
import dev.detekt.test.lint
import dev.detekt.test.utils.compileForTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.StringReader
import kotlin.test.assertEquals

internal class SingleUsePrivateFunctionTest {
    private val rule = SingleUsePrivateFunction(Config.empty)

    private fun ruleWith(complexityRule: String, key: String, value: Int): SingleUsePrivateFunction {
        val settings = """
            architecture:
              SingleUsePrivateFunction:
                active: true
            complexity:
              $complexityRule:
                $key: $value
        """.trimIndent()
        return SingleUsePrivateFunction(
            YamlConfig.load(StringReader(settings)).subConfig("architecture").subConfig("SingleUsePrivateFunction")
        )
    }

    @Test
    fun GIVEN_private_functions_called_from_one_place_WHEN_linted_THEN_reports_each() {
        val code = """
            class Cart {
                fun total(lines: List<Int>): Int {
                    return totalOf(lines)
                }

                private fun totalOf(lines: List<Int>): Int = lines.sum()
            }

            private fun helper(): Int = 1

            fun use(): Int = helper()

            private fun format(value: Int): String {
                val text = value.toString()
                return text.padStart(3)
            }

            fun show(value: Int): String {
                return format(value)
            }
        """.trimIndent()

        val messages = rule.lint(code).map(Finding::message)

        assertEquals(3, messages.size)
        assertEquals(
            "The private function 'totalOf' is called only from 'total': write its body inline at the call; a " +
                "function stays only where a rule extracts it (a body over LongMethod or NestedBlockDepth, a " +
                "@Composable, a pure transition in util).",
            messages.first()
        )
    }

    @Test
    fun GIVEN_functions_a_rule_keeps_or_that_cannot_be_inlined_WHEN_linted_THEN_reports_nothing() {
        val code = """
            class Calls {
                private val seed = unused()

                fun first() = shared() + shared()

                private fun shared(): Int = 1

                fun second() = early(1)

                private fun early(value: Int): Int {
                    if (value > 1) return 1
                    return 2
                }

                private fun overloaded(value: Int) = value

                private fun overloaded(value: String) = value.length

                fun third() = overloaded(1)

                fun fourth() = listOf(1).map(::referenced)

                private fun referenced(value: Int) = value

                private fun spin(value: Int): Int = if (value > 0) spin(value - 1) else 0

                @Composable
                private fun Shown() = Unit

                fun fifth() = Shown()

                private fun Int.extension() = this

                fun sixth() = 1.extension()

                private fun <T> generic(value: T) = value

                fun seventh() = generic(1)

                private fun dead() = 1

                private fun unused() = 1
            }

            fun ninth() {
                class Local {
                    val x = local()
                }
            }

            private fun local() = 1
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_util_package_and_test_sources_WHEN_linted_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val code = """
            package x.util

            private fun helper(): Int = 1

            fun use(): Int = helper()
        """.trimIndent()
        val testFile = File(directory, "src/test/kotlin/x/Support.kt")
        testFile.parentFile.mkdirs()
        testFile.writeText(code.replace("package x.util", ""))

        assertEquals(0, rule.lint(code).size + rule.lint(compileForTest(testFile.toPath())).size)
    }

    @Test
    fun GIVEN_project_long_method_and_nesting_limits_WHEN_linted_THEN_keeps_a_function_the_inline_would_overgrow() {
        val code = """
            fun run(flag: Boolean, value: Int): Int {
                if (flag) {
                    return inner(value)
                }
                return 0
            }

            private fun inner(value: Int): Int {
                val result = if (value > 1) 1 else 2
                return result
            }
        """.trimIndent()
        val shortMethod = ruleWith("LongMethod", "allowedLines", 5)
        val shallow = ruleWith("NestedBlockDepth", "allowedDepth", 1)

        assertEquals(1, rule.lint(code).size)
        assertEquals(0, shortMethod.lint(code).size)
        assertEquals(0, shallow.lint(code).size)
    }
}

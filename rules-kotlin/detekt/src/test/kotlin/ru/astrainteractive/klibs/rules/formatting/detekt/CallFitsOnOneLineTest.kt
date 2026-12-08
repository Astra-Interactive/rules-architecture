@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.formatting.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.core.config.YamlConfig
import dev.detekt.test.lint
import org.junit.jupiter.api.Test
import java.io.StringReader
import kotlin.test.assertEquals

internal class CallFitsOnOneLineTest {
    private val rule = CallFitsOnOneLine(Config.empty)

    @Test
    fun GIVEN_wrapped_calls_with_one_or_two_arguments_that_fit_WHEN_linted_THEN_reports_each() {
        val code = """
            open class Base(val first: Int, val second: Int)

            class Child : Base(
                1,
                2
            )

            fun run(items: List<Int>) {
                val total = compute(
                    items,
                    1
                )
                val chained = items
                    .filter(
                        { value -> value > 1 }
                    )
                remember(
                    total
                ) { total }
                val pair = pair(
                    1,
                    2,
                )
            }
        """.trimIndent()

        val messages = rule.lint(code).map(Finding::message)

        assertEquals(5, messages.size)
        assertEquals(
            "'Base' takes 2 argument(s) and the call fits within MaxLineLength on one line: write the call on one " +
                "line.",
            messages.first()
        )
    }

    @Test
    fun GIVEN_calls_that_cannot_or_need_not_be_joined_WHEN_linted_THEN_reports_nothing() {
        val code = """
            fun run(items: List<Int>) {
                val many = listOf(
                    1,
                    2,
                    3
                )
                val oneLine = compute(items, 1)
                val multiline = build(
                    buildString {
                        append(1)
                    }
                )
                val commented = compute(
                    // the list
                    items,
                    1
                )
                val lambda = items.fold(0) { sum, value ->
                    sum + value
                }
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_project_max_line_length_WHEN_linted_THEN_joined_line_is_measured_with_head_and_tail() {
        val code = """
            fun run() {
                compute(
                    1,
                    2
                )
            }
        """.trimIndent()
        val tail = """
            fun run() {
                compute(
                    1,
                    2
                ).plus(someLongNameHere)
            }
        """.trimIndent()
        val settings = """
            architecture:
              CallFitsOnOneLine:
                active: true
            style:
              MaxLineLength:
                maxLineLength: 20
        """.trimIndent()
        val narrow = YamlConfig.load(StringReader(settings)).subConfig("architecture").subConfig("CallFitsOnOneLine")

        assertEquals(1, CallFitsOnOneLine(narrow).lint(code).size)
        assertEquals(0, CallFitsOnOneLine(narrow).lint(tail).size)
        assertEquals(1, rule.lint(tail).size)
    }
}

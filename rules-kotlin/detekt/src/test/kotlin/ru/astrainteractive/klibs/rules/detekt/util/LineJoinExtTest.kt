@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.detekt.util

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class LineJoinExtTest {
    @Test
    fun GIVEN_wrapped_arguments_chain_and_lambda_WHEN_joined_THEN_gives_the_one_line_form() {
        val arguments = """
            foo(
                a,
                b
            )
        """.trimIndent()
        val chain = """
            state
                .asStateFlow()
        """.trimIndent()
        val safeChain = """
            a
                ?.b
        """.trimIndent()
        val elvis = """
            a
                ?: b
        """.trimIndent()
        val lambda = """
            { value ->
                value.name
            }
        """.trimIndent()
        val index = """
            items[
                0
            ]
        """.trimIndent()

        assertEquals("foo(a, b)", arguments.joinWrappedLines())
        assertEquals("state.asStateFlow()", chain.joinWrappedLines())
        assertEquals("a?.b", safeChain.joinWrappedLines())
        assertEquals("a ?: b", elvis.joinWrappedLines())
        assertEquals("{ value -> value.name }", lambda.joinWrappedLines())
        assertEquals("items[0]", index.joinWrappedLines())
    }

    @Test
    fun GIVEN_line_break_at_the_edges_WHEN_joined_THEN_keeps_one_space() {
        val edges = """
foo
"""

        assertEquals(" foo ", edges.joinWrappedLines())
    }

    @Test
    fun GIVEN_wrapped_call_WHEN_line_length_measured_THEN_adds_head_joined_text_and_tail() {
        val text = """
            |    call(
            |        x
            |    ) trailing
            |next
        """.trimMargin()
        val short = """
a(
 x
)
        """.trimIndent()

        val length = text.joinedLineLength(
            start = text.indexOf('('),
            end = text.indexOf(')').plus(1),
            joinedLength = "(x)".length
        )

        assertEquals("    call(x) trailing".length, length)
        assertEquals(4, short.joinedLineLength(start = 1, end = short.length, joinedLength = 3))
    }
}

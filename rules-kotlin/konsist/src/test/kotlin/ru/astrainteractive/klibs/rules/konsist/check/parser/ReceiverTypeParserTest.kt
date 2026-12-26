@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.parser

import org.junit.jupiter.api.Test
import ru.astrainteractive.klibs.rules.konsist.check.model.FunctionType
import ru.astrainteractive.klibs.rules.konsist.check.model.NamedType
import kotlin.test.assertEquals

internal class ReceiverTypeParserTest {

    @Test
    fun GIVEN_annotation_before_variance_in_a_type_argument_WHEN_parsed_THEN_reads_the_argument_type() {
        val coloring = NamedType("Coloring", emptyList())

        assertEquals(
            NamedType("List", listOf(coloring)),
            ReceiverTypeParser("List<@Foo out Coloring>").parse()
        )
        assertEquals(
            NamedType("MutableList", listOf(coloring)),
            ReceiverTypeParser("MutableList<@Foo(1) in Coloring>").parse()
        )
        assertEquals(
            NamedType("Array", listOf(coloring)),
            ReceiverTypeParser("Array<out @Foo Coloring>").parse()
        )
    }

    @Test
    fun GIVEN_modifier_words_as_parameter_names_WHEN_parsed_THEN_reads_the_parameter_type() {
        val coloring = NamedType("Coloring", emptyList())
        val expected = FunctionType(null, listOf(coloring))

        assertEquals(expected, ReceiverTypeParser("((suspend: Coloring) -> Unit)").parse())
        assertEquals(expected, ReceiverTypeParser("((out: Coloring) -> Unit)").parse())
        assertEquals(expected, ReceiverTypeParser("(suspend (suspend: Coloring) -> Unit)").parse())
    }
}

@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.model.util

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class TypePathTest {

    @Test
    fun GIVEN_type_text_WHEN_read_THEN_returns_the_outer_and_inner_type_names() {
        assertEquals(listOf("TagDTO", "Real"), typePathOf("model.TagDTO.Real?"))
        assertEquals(listOf("Jail"), typePathOf("Jail<Inmate>"))
    }

    @Test
    fun GIVEN_text_with_an_empty_segment_WHEN_read_THEN_skips_the_empty_segment() {
        assertEquals(listOf("B"), typePathOf("a..B"))
        assertEquals(listOf("Outer", "Inner"), typePathOf("pkg..Outer.Inner"))
        assertEquals(emptyList(), typePathOf("."))
        assertEquals(emptyList(), typePathOf(""))
    }
}

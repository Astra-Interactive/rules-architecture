@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.layout.model

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class KindTest {

    @Test
    fun GIVEN_project_words_WHEN_segments_looked_up_THEN_they_join_the_default_kinds() {
        val vocabulary = Vocabulary(
            entryPointWords = setOf("slot"),
            technologyWords = setOf("mongo"),
            extensionKinds = emptySet(),
            roleKinds = emptySet()
        )

        assertEquals(
            listOf(
                Kind.ENTRY_POINT,
                Kind.IMPLEMENTATION,
                Kind.IMPLEMENTATION,
                Kind.ENTRY_POINT,
                Kind.MODEL,
                null,
                null,
                null
            ),
            listOf(
                "slot",
                "mongo",
                "decorator",
                "command",
                "model",
                "rating",
                "jail",
                "konsist"
            ).map { segment -> Kind.fromSegment(segment, vocabulary) }
        )
    }

    @Test
    fun GIVEN_default_vocabulary_WHEN_builtin_role_kind_segments_looked_up_THEN_all_ten_are_roles_and_state_is_not() {
        val vocabulary = Vocabulary(
            entryPointWords = emptySet(),
            technologyWords = emptySet(),
            extensionKinds = emptySet(),
            roleKinds = emptySet()
        )
        val builtInRoleKinds = listOf(
            "policy",
            "strategy",
            "builder",
            "pipeline",
            "codec",
            "parser",
            "formatter",
            "resolver",
            "paginator",
            "spec"
        )

        assertEquals(
            List(builtInRoleKinds.size) { Kind.ROLE },
            builtInRoleKinds.map { segment -> Kind.fromSegment(segment, vocabulary) }
        )
        assertEquals(
            listOf(null, null),
            listOf("state", "registry").map { segment -> Kind.fromSegment(segment, vocabulary) }
        )
    }

    @Test
    fun GIVEN_configured_role_kind_words_WHEN_segments_looked_up_THEN_they_join_builtin_role_kinds() {
        val vocabulary = Vocabulary(
            entryPointWords = emptySet(),
            technologyWords = emptySet(),
            extensionKinds = emptySet(),
            roleKinds = setOf("limiter", "codec")
        )

        assertEquals(
            listOf(
                Kind.ROLE,
                Kind.ROLE,
                null,
                Kind.UTIL
            ),
            listOf(
                "limiter",
                "codec",
                "registry",
                "util"
            ).map { segment -> Kind.fromSegment(segment, vocabulary) }
        )
    }

    @Test
    fun GIVEN_feature_segment_WHEN_looked_up_THEN_it_is_an_entry_point_kind_and_its_plural_is_not() {
        val vocabulary = Vocabulary(
            entryPointWords = emptySet(),
            technologyWords = emptySet(),
            extensionKinds = emptySet(),
            roleKinds = emptySet()
        )

        assertEquals(
            listOf(Kind.ENTRY_POINT, null),
            listOf("feature", "features").map { segment -> Kind.fromSegment(segment, vocabulary) }
        )
    }
}

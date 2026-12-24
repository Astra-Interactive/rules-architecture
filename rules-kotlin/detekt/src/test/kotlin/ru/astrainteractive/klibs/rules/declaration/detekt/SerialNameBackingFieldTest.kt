@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.declaration.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.test.lint
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class SerialNameBackingFieldTest {
    private val rule = SerialNameNotProvided(Config.empty)

    private fun lintMessages(declaration: String): List<String> {
        val imports = listOf(
            "import kotlinx.serialization.SerialName",
            "import kotlinx.serialization.Serializable"
        )
        val code = imports.joinToString(separator = "\n", postfix = "\n\n") + declaration.trimIndent()
        return rule.lint(code).map(Finding::message)
    }

    @Test
    fun GIVEN_computed_property_WHEN_linted_THEN_reports_nothing() {
        val declaration = """
            @Serializable
            data class Announcements(@SerialName("interval") val intervalSeconds: Long) {
                val interval: Duration get() = intervalSeconds.seconds
            }
        """

        assertEquals(emptyList(), lintMessages(declaration))
    }

    @Test
    fun GIVEN_computed_var_WHEN_linted_THEN_reports_nothing() {
        val declaration = """
            @Serializable
            class Announcements(@SerialName("interval") var intervalSeconds: Long) {
                var intervalMinutes: Long
                    get() = intervalSeconds / 60
                    set(value) {
                        intervalSeconds = value * 60
                    }
            }
        """

        assertEquals(emptyList(), lintMessages(declaration))
    }

    @Test
    fun GIVEN_getter_that_names_field_of_something_else_WHEN_linted_THEN_reports_nothing() {
        val declaration = """
            @Serializable
            class Form(@SerialName("input") val input: Input) {
                val name: String get() = input.field
                val copy: Input get() = Input(field = "name")
                val called: String get() = input.field()
            }
        """

        assertEquals(emptyList(), lintMessages(declaration))
    }

    @Test
    fun GIVEN_interface_property_WHEN_linted_THEN_reports_nothing() {
        val declaration = """
            @Serializable
            sealed interface Announcement {
                val text: LocalizedText
            }
        """

        assertEquals(emptyList(), lintMessages(declaration))
    }

    @Test
    fun GIVEN_abstract_class_WHEN_linted_THEN_reports_only_the_property_with_a_value() {
        val declaration = """
            @Serializable
            abstract class Announcement {
                abstract val text: String
                open val sound: String = "bell"
            }
        """

        assertEquals(listOf("Annotate 'sound' with @SerialName."), lintMessages(declaration))
    }

    @Test
    fun GIVEN_delegated_property_WHEN_linted_THEN_reports_nothing() {
        val declaration = """
            @Serializable
            class Announcement(@SerialName("text") val text: String) {
                val words: List<String> by lazy { text.split(' ') }
            }
        """

        assertEquals(emptyList(), lintMessages(declaration))
    }

    @Test
    fun GIVEN_accessors_that_use_field_WHEN_linted_THEN_reports_the_properties() {
        val declaration = """
            @Serializable
            class Announcement {
                val text: String = "text"
                    get() = field.trim()
                var sound: String = "bell"
                    set(value) {
                        field = value.trim()
                    }
                val volume: Int
                    get() = field + 1

                init {
                    volume = 1
                }
            }
        """

        assertEquals(
            listOf(
                "Annotate 'text' with @SerialName.",
                "Annotate 'sound' with @SerialName.",
                "Annotate 'volume' with @SerialName."
            ),
            lintMessages(declaration)
        )
    }

    @Test
    fun GIVEN_property_filled_after_its_declaration_WHEN_linted_THEN_reports_it() {
        val declaration = """
            @Serializable
            class Announcement {
                lateinit var text: String
                val sound: String

                init {
                    sound = "bell"
                }
            }
        """

        assertEquals(
            listOf("Annotate 'text' with @SerialName.", "Annotate 'sound' with @SerialName."),
            lintMessages(declaration)
        )
    }

    @Test
    fun GIVEN_explicit_backing_field_WHEN_linted_THEN_reports_the_property() {
        val declaration = """
            @Serializable
            class Announcement {
                val words: List<String>
                    field = mutableListOf<String>()
            }
        """

        assertEquals(listOf("Annotate 'words' with @SerialName."), lintMessages(declaration))
    }

    @Test
    fun GIVEN_overrides_with_a_value_WHEN_linted_THEN_reports_constructor_and_body_property() {
        val declaration = """
            @Serializable
            class Broadcast(override val text: String, override var sound: String) : Announcement {
                override val channel: String = "all"
            }
        """

        assertEquals(
            listOf(
                "Annotate 'text' with @SerialName.",
                "Annotate 'sound' with @SerialName.",
                "Annotate 'channel' with @SerialName."
            ),
            lintMessages(declaration)
        )
    }
}

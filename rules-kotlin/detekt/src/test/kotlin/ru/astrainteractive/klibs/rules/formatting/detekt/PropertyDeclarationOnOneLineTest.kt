@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.formatting.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.core.config.YamlConfig
import dev.detekt.test.lint
import org.junit.jupiter.api.Test
import java.io.StringReader
import kotlin.test.assertEquals

internal class PropertyDeclarationOnOneLineTest {
    private val rule = PropertyDeclarationOnOneLine(Config.empty)

    @Test
    fun GIVEN_wrapped_initializers_that_fit_on_one_line_WHEN_linted_THEN_reports_each() {
        val code = """
            class Holder {
                override val model: StateFlow<TagsSelectorState> = tagsSelectorFeature
                    .state
                    .asStateFlow()

                private val options = listOf(
                    first,
                    second
                )

                val mapped = values.map { value ->
                    value.name
                }
            }
        """.trimIndent()

        val messages = rule.lint(code).map(Finding::message)

        assertEquals(3, messages.size)
        assertEquals(
            "'model' is wrapped inside its initializer but fits within MaxLineLength on one line: write the " +
                "declaration on one line.",
            messages.first()
        )
    }

    @Test
    fun GIVEN_initializers_that_cannot_be_joined_or_are_other_rules_WHEN_linted_THEN_reports_nothing() {
        val code = """
            val one = compute(1)

            val afterEquals =
                compute(
                    1
                )

            val many = listOf(
                1,
                2,
                3
            )

            val commented = compute(
                // the value
                1
            )

            val text = ${"\"\"\""}
                first
                second
            ${"\"\"\""}

            val action = run {
                first()
                second()
            }

            val chosen = when (kind) {
                1 -> "one"
                else -> "many"
            }

            val lazyValue by lazy {
                compute(
                    1
                )
            }

            val guarded = try {
                compute(1)
            } catch (t: Exception) {
                0
            }

            val shape = object : Shape {
                override fun area() = 1
            }

            val branch = if (flag) {
                1
            } else {
                2
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_project_max_line_length_WHEN_linted_THEN_reports_only_a_declaration_that_fits() {
        val code = """
            val long = firstReceiver
                .second()
                .third()
        """.trimIndent()
        val settings = """
            architecture:
              PropertyDeclarationOnOneLine:
                active: true
            style:
              MaxLineLength:
                maxLineLength: 20
        """.trimIndent()
        val narrow = YamlConfig.load(StringReader(settings))
            .subConfig("architecture")
            .subConfig("PropertyDeclarationOnOneLine")

        assertEquals(0, PropertyDeclarationOnOneLine(narrow).lint(code).size)
        assertEquals(1, rule.lint(code).size)
    }
}

@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.cast.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.core.config.YamlConfig
import dev.detekt.test.lint
import org.junit.jupiter.api.Test
import java.io.StringReader
import kotlin.test.assertEquals

internal class TryCastOverSafeCastTest {
    private val mikroRule = TryCastOverSafeCast(YamlConfig.load(StringReader("mikroCore: true")))

    @Test
    fun GIVEN_safe_casts_in_a_project_with_mikro_WHEN_linted_THEN_reports_each_with_the_replacement() {
        val code = """
            fun items(state: Any, label: Any?) {
                val items = (state as? CheckoutState.Content)?.items
                val text = label as? String
                val size = (label as? List<*>)?.size
            }
        """.trimIndent()

        val messages = mikroRule.lint(code).map(Finding::message)

        assertEquals(3, messages.size)
        assertEquals(
            "Replace 'state as? CheckoutState.Content' with state.tryCast<CheckoutState.Content>() " +
                "(?.tryCast<CheckoutState.Content>() on a nullable value): mikro-core is in the version catalog, " +
                "and tryCast reads left to right without parentheses.",
            messages.first()
        )
    }

    @Test
    fun GIVEN_safe_casts_in_a_project_without_mikro_WHEN_linted_THEN_reports_nothing() {
        val code = """
            fun items(state: Any) = (state as? CheckoutState.Content)?.items
        """.trimIndent()

        assertEquals(0, TryCastOverSafeCast(Config.empty).lint(code).size)
    }

    @Test
    fun GIVEN_try_cast_hard_cast_and_is_check_WHEN_linted_THEN_reports_nothing() {
        val code = """
            fun items(state: Any, label: Any?): Int {
                val items = state.tryCast<CheckoutState.Content>()?.items
                val hard = state as CheckoutState.Content
                if (label is String) return label.length
                return hard.items.size
            }
        """.trimIndent()

        assertEquals(0, mikroRule.lint(code).size)
    }

    @Test
    fun GIVEN_safe_cast_to_a_type_parameter_WHEN_linted_THEN_reports_only_the_reified_one() {
        val code = """
            fun <T> plain(value: Any): T? = value as? T

            inline fun <reified T> reified(value: Any): T? = value as? T

            class Holder<T>(private val value: Any) {
                fun read(): List<T>? = value as? List<T>

                fun <R> mixed(other: Any): R? = other as? Map<T, R>
            }
        """.trimIndent()

        assertEquals(1, mikroRule.lint(code).size)
    }

    @Test
    fun GIVEN_safe_cast_in_a_multiline_chain_WHEN_linted_THEN_reports_it() {
        val code = """
            fun principal(principals: Flow<Any>) = principals.getFlow()
                .first()
                as? Principal.Token
        """.trimIndent()

        assertEquals(1, mikroRule.lint(code).size)
    }
}

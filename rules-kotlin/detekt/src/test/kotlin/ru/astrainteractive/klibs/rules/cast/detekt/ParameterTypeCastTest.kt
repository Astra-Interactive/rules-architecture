@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.cast.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.createEnvironment
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class ParameterTypeCastTest {
    private val rule = ParameterTypeCast(Config.empty)
    private val environment = createEnvironment()

    @Test
    fun GIVEN_recipient_cast_to_pick_a_locale_WHEN_linted_with_types_THEN_reports_the_try_cast() {
        val code = """
            open class Recipient

            interface LocaleOwner {
                val locale: String
            }

            class Message {
                fun render(locale: String): String = locale
            }

            val defaultLocale = "en"

            inline fun <reified T : Any> Any.tryCast(): T? = this as? T

            fun Message.format(recipient: Recipient): String {
                val locale = recipient.tryCast<LocaleOwner>()?.locale ?: defaultLocale
                return render(locale)
            }
        """.trimIndent()

        val messages = rule.lintWithContext(environment, code).map(Finding::message)

        assertEquals(
            listOf(
                "Ask for 'LocaleOwner' in the signature instead of checking the parameter 'recipient' with " +
                    "'tryCast': a failed check silently changes the behaviour instead of failing to compile " +
                    "(function-body.kt.md, A function asks for the exact type)."
            ),
            messages
        )
    }

    @Test
    fun GIVEN_function_that_asks_for_the_exact_type_WHEN_linted_with_types_THEN_reports_nothing() {
        val code = """
            interface LocaleOwner {
                val locale: String
            }

            class Message {
                fun render(locale: String): String = locale
            }

            fun Message.format(recipient: LocaleOwner): String = render(recipient.locale)
        """.trimIndent()

        assertEquals(0, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_every_kind_of_check_on_parameters_WHEN_linted_with_types_THEN_reports_each_with_its_operator() {
        val code = """
            inline fun <reified T : Any> Any.tryCast(): T? = this as? T

            fun describe(value: Any, label: Any?, other: Any, third: Any?, fourth: Any, fifth: Any?): Int {
                if (value is String) return 1
                if (label !is Int) return 2
                val text = other as String
                val number = third as? Int
                val chosen = fifth?.tryCast<Byte>()
                return when (fourth) {
                    is Long -> 3
                    !is Short -> 4
                    else -> 5
                }
            }

            fun subjectless(value: Any): Int = when {
                value is Double -> 1
                else -> 2
            }

            fun <T> generic(item: T): Boolean = item is String

            fun lambdas(items: List<Int>, value: Any) {
                items.forEach { item -> if (value is String) println(item) }
            }

            class Router {
                fun route(target: Any) = (target) is Float

                fun nested(outer: Any) {
                    fun inner() = outer as? Char
                    inner()
                }
            }
        """.trimIndent()

        val messages = rule.lintWithContext(environment, code).map(Finding::message)

        assertEquals(12, messages.size)
        assertEquals(
            listOf("is", "!is", "as", "as?", "tryCast", "is", "!is", "is", "is", "is", "is", "as?"),
            messages.map { message -> message.substringAfter("' with '").substringBefore("'") }
        )
        assertEquals(
            "Ask for 'String' in the signature instead of checking the parameter 'value' with 'is': a failed " +
                "check silently changes the behaviour instead of failing to compile (function-body.kt.md, A " +
                "function asks for the exact type).",
            messages.first()
        )
    }

    @Test
    fun GIVEN_sealed_throwable_override_and_widening_checks_WHEN_linted_with_types_THEN_reports_nothing() {
        val code = """
            sealed interface State

            class Content : State

            sealed class Event

            class Click : Event()

            class Money(val amount: Int) {
                override fun equals(other: Any?): Boolean {
                    if (other !is Money) return false
                    return amount == other.amount
                }

                override fun hashCode(): Int = amount
            }

            interface Handler {
                fun onEvent(event: Any)
            }

            class Printer : Handler {
                override fun onEvent(event: Any) {
                    if (event is String) println(event)
                }
            }

            fun narrow(state: State): State {
                if (state !is Content) return state
                return state
            }

            fun route(event: Event?): Int = when (event) {
                is Click -> 1
                null -> 0
            }

            fun reason(t: Throwable, cause: Throwable?, io: java.io.IOException): String {
                if (t is IllegalStateException) return "state"
                val runtime = cause as? RuntimeException
                if (io is java.io.FileNotFoundException) return "file"
                return runtime?.message.orEmpty()
            }

            fun length(text: String?, any: Any?): Int {
                if (text is String) return text.length
                val value = text as String
                val same = any as Any
                return value.length + same.hashCode()
            }
        """.trimIndent()

        assertEquals(0, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_checks_on_locals_lambda_constructor_and_catch_parameters_WHEN_linted_with_types_THEN_reports_nothing() {
        val code = """
            inline fun <reified T : Any> Any.tryCast(): T? = this as? T

            class Holder(private val value: Any, input: Any) {
                val text = input as? String

                fun read() = value is String
            }

            fun locals(items: List<Any>, value: Any) {
                val local: Any = items.first()
                if (local is String) println(local)
                items.forEach { item -> if (item is String) println(item) }
                val casted = items.first() as String
                val tried = local.tryCast<String>()
                val computed = value.toString() is String
                val shadowed = { value: Any -> value is String }
                val length = value.hashCode()
                val named = value.cast<String>()
                try {
                    println(length)
                } catch (error: Exception) {
                    if (error is RuntimeException) println(error)
                }
            }

            fun <T : Any> Any.cast(): T? = null
        """.trimIndent()

        assertEquals(0, rule.lintWithContext(environment, code).size)
    }
}

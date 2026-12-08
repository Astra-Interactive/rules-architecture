@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.naming.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.createEnvironment
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class ThrowableNameTest {
    private val rule = ThrowableName(Config.empty)
    private val environment = createEnvironment()

    @Test
    fun GIVEN_throwables_not_named_t_WHEN_linted_with_types_THEN_reports_catch_lambda_and_function_parameters() {
        val code = """
            import java.io.IOException

            fun load(block: () -> Int): Result<Int> {
                return try {
                    Result.success(block())
                } catch (e: IOException) {
                    Result.failure(e)
                }
            }

            fun recover(result: Result<Int>): Int {
                result.onFailure { error -> println(error) }
                return result.getOrElse { exception -> 0 }
            }

            fun toOrderError(cause: Throwable): String = cause.message.orEmpty()

            fun describe(cause: Throwable?, fatal: IOException): String = fatal.message.orEmpty() + cause
        """.trimIndent()

        val findings = rule.lintWithContext(environment, code)

        assertEquals(6, findings.size)
        assertEquals(
            "Rename the Throwable 'e' to 't': a Throwable is the one short name, a descriptive name stays only " +
                "for a second throwable in the scope (cause, ioException) and for an override's parameter.",
            findings.map(Finding::message).first()
        )
    }

    @Test
    fun GIVEN_t_overrides_second_throwables_and_other_types_WHEN_linted_with_types_THEN_reports_nothing() {
        val code = """
            import java.io.IOException

            interface Reporter {
                fun report(t: Throwable)
            }

            class Console : Reporter {
                override fun report(error: Throwable) = Unit
            }

            class PaymentFailure

            fun load(block: () -> Int): Int {
                return try {
                    block()
                } catch (t: IOException) {
                    try {
                        block()
                    } catch (cause: IllegalStateException) {
                        throw t
                    }
                }
            }

            fun fold(result: Result<Int>): Int {
                result.onFailure { t -> println(t) }
                return result.fold({ value -> value }, { _ -> 0 })
            }

            fun rename(error: String, failure: PaymentFailure, t: Throwable, cause: Throwable): String {
                return error + failure + t + cause
            }

            fun names(values: List<String>) = values.map { error -> error.length }
        """.trimIndent()

        assertEquals(0, rule.lintWithContext(environment, code).size)
    }
}

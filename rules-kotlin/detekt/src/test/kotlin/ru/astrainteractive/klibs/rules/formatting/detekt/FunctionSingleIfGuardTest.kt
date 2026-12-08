@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.formatting.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.test.lint
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class FunctionSingleIfGuardTest {
    private val rule = FunctionSingleIfGuard(Config.empty)

    @Test
    fun GIVEN_functions_of_one_if_around_several_statements_WHEN_linted_THEN_reports_each() {
        val code = """
            class Banner(private val items: List<Int>) {
                fun show(isVisible: Boolean) {
                    if (isVisible) {
                        println(items)
                        println(isVisible)
                    }
                }

                override fun toString(): String {
                    fun render(count: Int) {
                        if (count > 0) {
                            println(count)
                            println(items)
                        }
                    }
                    render(items.size)
                    return ""
                }

                suspend fun hide(isVisible: Boolean) {
                    if (isVisible) {
                        println(items)
                        println(isVisible)
                    }
                }
            }

            val anonymous = fun(count: Int) {
                if (count > 0) {
                    println(count)
                    println(count)
                }
            }
        """.trimIndent()

        val messages = rule.lint(code).map(Finding::message)

        assertEquals(4, messages.size)
        assertEquals(
            "Invert the condition into a guard, 'if (!condition) return', and put the body after it: a function " +
                "whose whole body is one if is a guard (expression-layout.kt.md, Guards in functions).",
            messages.first()
        )
    }

    @Test
    fun GIVEN_guards_if_else_one_statement_ifs_and_other_bodies_WHEN_linted_THEN_reports_nothing() {
        val code = """
            fun show(isVisible: Boolean) {
                if (!isVisible) return
                println(isVisible)
                println(isVisible)
            }

            fun pick(stage: Int) {
                if (stage > 0) {
                    println(stage)
                    println(stage)
                } else {
                    println(0)
                }
            }

            fun log(stage: Int) {
                if (stage > 0) println(stage)
            }

            fun logInBraces(stage: Int) {
                if (stage > 0) {
                    println(stage)
                }
            }

            fun follow(stage: Int) {
                if (stage > 0) {
                    println(stage)
                    println(stage)
                }
                println(stage)
            }

            fun expression(stage: Int) = if (stage > 0) println(stage) else Unit

            fun empty() {
            }

            abstract class Template {
                abstract fun render(stage: Int)
            }

            val lambda = { stage: Int ->
                if (stage > 0) {
                    println(stage)
                    println(stage)
                }
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }
}

@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.declaration.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.test.lint
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class ReassignedLocalVarTest {
    private val rule = ReassignedLocalVar(Config.empty)

    @Test
    fun GIVEN_vars_assigned_only_in_loops_and_branches_WHEN_linted_THEN_reports_each() {
        val code = """
            fun run(lines: List<Int>, flag: Boolean, kind: Int): Int {
                var total = 0
                for (line in lines) {
                    total += line
                }
                var label = "none"
                if (flag) {
                    label = "flag"
                } else if (kind > 1) {
                    label = "kind"
                }
                var size: Int
                when (kind) {
                    1 -> size = 1
                    else -> size = 2
                }
                var found: Int? = null
                for (line in lines) {
                    if (line > 2) {
                        found = line
                        break
                    }
                }
                return total + label.length + size + (found ?: 0)
            }
        """.trimIndent()

        val messages = rule.lint(code).map(Finding::message)

        assertEquals(4, messages.size)
        assertEquals(
            "The local var 'total' is reassigned in a loop: build the result as one expression (fold, sumOf, map, " +
                "buildList, joinToString, or a val initialized by an if or when expression).",
            messages.first()
        )
        assertEquals(
            "The local var 'label' is reassigned in a branch: build the result as one expression (fold, sumOf, " +
                "map, buildList, joinToString, or a val initialized by an if or when expression).",
            messages[1]
        )
    }

    @Test
    fun GIVEN_cursors_state_lambdas_shadowing_and_properties_WHEN_linted_THEN_reports_nothing() {
        val code = """
            fun run(lines: List<Int>, flag: Boolean): Int {
                var node: Node? = head()
                while (node != null) {
                    node = node.next
                }
                var done = false
                do {
                    done = step()
                } while (!done)
                var latest = 0
                latest = compute()
                if (flag) latest = 3
                var captured = 0
                lines.forEach { line -> captured += line }
                var shadow = 0
                for (line in lines) {
                    var shadow = line
                    shadow += 1
                }
                var previous = 0
                for (line in lines) {
                    consume(previous, line)
                    previous = line
                }
                var steps = 0
                while (steps < 3) {
                    steps++
                }
                var untouched = 0
                val delegated by lazy { 1 }
                val total = lines.fold(0) { sum, line -> sum + line }
                return total + untouched + shadow
            }

            class Counter {
                var count = 0

                fun increment(lines: List<Int>) {
                    for (line in lines) {
                        count += line
                    }
                }
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_var_carried_through_a_loop_that_reads_it_WHEN_linted_THEN_reports_nothing() {
        val code = """
            class ScopeWalker {
                private fun isValueInScope(call: KtCallExpression, name: String): Boolean {
                    var child: PsiElement = call
                    for (scope in call.parents) {
                        if (name in scopeNames(scope, child)) return true
                        child = scope
                    }
                    return false
                }

                override fun visitExpression(expression: KtExpression) {
                    val steps = findSteps(expression)
                    var hasCall = steps.first().receiver is KtCallExpression
                    if (!hasCall && steps.none(Step::isCall)) return
                    for (current in steps.filterNot(Step::isProperty)) {
                        if (current.isCall && !hasCall) {
                            hasCall = true
                        } else if (!hasLineBreakBetween(current.receiver, current.operator)) {
                            report(current)
                        }
                    }
                }
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }
}

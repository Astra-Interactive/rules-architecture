@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.naming.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.createEnvironment
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class VerbReturnTypeTest {
    private val rule = VerbReturnType(Config.empty)
    private val environment = createEnvironment()

    @Test
    fun GIVEN_verbs_with_the_wrong_return_type_WHEN_linted_with_types_THEN_reports_each() {
        val code = """
            class Jail

            fun createJail(name: String): Jail = Jail()

            fun parseOrder(raw: String): Int = raw.length

            fun findPlan(id: Int): Jail = Jail()

            fun isSentenceOver(now: Int): Int = now

            fun hasPermission(): String = ""

            fun canRead(): Boolean? = null

            fun shouldRetry() {
            }

            fun formatPrice(price: Int): Int = price
        """.trimIndent()

        val messages = rule.lintWithContext(environment, code).map(Finding::message)

        assertEquals(8, messages.size)
        assertEquals(
            "Return Result from 'createJail', or take another verb from the verb table: a create or parse " +
                "function returns Result (function-naming.kt.md, Verb return types).",
            messages.first()
        )
        assertEquals(
            "Return a nullable type from 'findPlan', or take another verb from the verb table: a find function " +
                "is a lookup that may return null, a collection is allowed (function-naming.kt.md, Verb return " +
                "types).",
            messages[2]
        )
        assertEquals(
            "Return Boolean from 'isSentenceOver', or take another verb from the verb table: an is, has, can or " +
                "should function is a predicate (function-naming.kt.md, Verb return types).",
            messages[3]
        )
        assertEquals(
            "Return String from 'formatPrice', or take another verb from the verb table: a format function turns " +
                "a value into text (function-naming.kt.md, Verb return types).",
            messages.last()
        )
    }

    @Test
    fun GIVEN_members_extensions_local_and_inferred_functions_WHEN_linted_with_types_THEN_reports_each() {
        val code = """
            class Jail

            interface Registry {
                fun findJail(id: Int): Jail
            }

            object Jails {
                fun createJail(): Jail = Jail()
            }

            class Cell {
                companion object {
                    fun findDefault(): Jail = Jail()
                }
            }

            fun String.parseSize() = length

            suspend fun isLoaded(): String = ""

            fun render() {
                fun hasCell(): Int = 1
            }
        """.trimIndent()

        val findings = rule.lintWithContext(environment, code)

        assertEquals(6, findings.size)
    }

    @Test
    fun GIVEN_verbs_with_the_matching_return_type_WHEN_linted_with_types_THEN_reports_nothing() {
        val code = """
            class Jail

            class Plan

            fun createJail(name: String): Result<Jail> = Result.success(Jail())

            fun parseOrder(raw: String): Result<Int> = Result.success(raw.length)

            fun findPlan(id: Int): Plan? = null

            fun findPlans(): List<Plan> = emptyList()

            fun findPlanById(): Map<Int, Plan> = emptyMap()

            fun findPlanSequence(): Sequence<Plan> = emptySequence()

            fun findPlanArray(): Array<Plan> = emptyArray()

            fun findPlanIds(): IntArray = intArrayOf()

            fun findPlanSet(): MutableSet<Plan> = mutableSetOf()

            fun findPlansOrNull(): List<Plan>? = null

            fun isSentenceOver(now: Int): Boolean = now > 0

            fun hasPermission(): Boolean = true

            fun canRead(): Boolean = true

            fun shouldRetry(): Boolean = false

            fun formatPrice(price: Int): String = price.toString()

            fun formatLabel(price: Int): StringBuilder = StringBuilder().append(price)

            fun formatTitle(): CharSequence = ""
        """.trimIndent()

        assertEquals(0, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_other_verbs_and_words_that_only_start_like_a_verb_WHEN_linted_with_types_THEN_reports_nothing() {
        val code = """
            fun isolate(): Int = 1

            fun hasher(): Int = 1

            fun canonical(): Int = 1

            fun shouldered(): Int = 1

            fun formatted(): Int = 1

            fun finder(): Int = 1

            fun creator(): Int = 1

            fun parser(): Int = 1

            fun loadPlan(): Int = 1

            fun buildJail(): Int = 1

            fun cancel() {
            }

            fun hashCodeOf(): Int = 1
        """.trimIndent()

        assertEquals(0, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_overrides_annotated_functions_and_companion_factories_WHEN_linted_with_types_THEN_reports_nothing() {
        val code = """
            annotation class Composable

            annotation class Test

            class Jail

            interface Source<T> {
                fun findNext(): T
            }

            class Names : Source<String> {
                override fun findNext(): String = ""
            }

            class Cell {
                companion object {
                    fun createDefault(): Cell = Cell()
                }
            }

            @Composable
            fun createBanner(): Int = 1

            @Test
            fun isReady() {
            }

            val anonymous = fun(): Int = 1
        """.trimIndent()

        assertEquals(0, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_types_that_cannot_be_known_WHEN_linted_with_types_THEN_reports_nothing() {
        val code = """
            fun <T> findAny(items: List<T>): T = items.first()

            fun findProperty(name: String) = System.getProperty(name)

            fun findMissing(): Missing = TODO()

            fun createMissing() = missing()
        """.trimIndent()

        val findings = rule.lintWithContext(
            environment,
            code,
            allowCompilationErrors = true
        )

        assertEquals(0, findings.size)
    }
}

@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.compose.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.test.lint
import dev.detekt.test.utils.compileContentForTest
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class ComposableFileTypeTest {
    private val rule = ComposableFileType(Config.empty)

    @Test
    fun GIVEN_component_with_member_render_WHEN_linted_THEN_accepts_the_component_file() {
        val code = """
            interface CheckoutComponent {
                @Composable fun Render()
            }
            class DefaultCheckoutComponent : CheckoutComponent {
                @Composable override fun Render() = Unit
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_types_beside_composables_WHEN_linted_THEN_reports_each_but_defaults() {
        val code = """
            data class SoftEdge(val edge: Float)

            enum class FadeSide { TOP, BOTTOM }

            object ButtonDefaults

            interface Fade

            @Composable
            fun ScrollFadeComposable() = Unit
        """.trimIndent()

        val messages = rule.lint(compileContentForTest(code, filename = "Button.kt")).map(Finding::message)

        assertEquals(3, messages.size)
        assertEquals(
            "Move 'SoftEdge' out of this composable file: a composable file declares no class; a data class goes " +
                "to model/, shared values to theme/ (arch-package.md, Files).",
            messages.first()
        )
    }

    @Test
    fun GIVEN_private_object_of_constants_beside_composables_WHEN_linted_THEN_accepts_it() {
        val code = """
            private object OrderSummaryDefaults {
                const val MAX_VISIBLE_ITEMS = 3
                val HighlightColor = Color(0xFF3D7BFF)
            }

            private object Empty

            @Composable
            fun OrderSummaryComposable() = Unit
        """.trimIndent()

        assertEquals(0, rule.lint(compileContentForTest(code, filename = "OrderSummaryComposable.kt")).size)
    }

    @Test
    fun GIVEN_private_object_with_behaviour_beside_composables_WHEN_linted_THEN_reports_it() {
        val code = """
            private object WithFunction {
                const val MAX_VISIBLE_ITEMS = 3
                fun computeAlpha(progress: Float): Float = progress
            }

            private object WithGetter {
                val alpha: Float get() = 1f
            }

            private object WithSupertype : Runnable {
                val limit = 3
            }

            internal object InternalConstants {
                const val LIMIT = 3
            }

            @Composable
            fun OrderSummaryComposable() = Unit
        """.trimIndent()

        val subjects = rule.lint(compileContentForTest(code, filename = "OrderSummaryComposable.kt"))
            .map { finding -> finding.message.substringAfter("Move '").substringBefore("'") }

        assertEquals(
            listOf(
                "WithFunction",
                "WithGetter",
                "WithSupertype",
                "InternalConstants"
            ),
            subjects
        )
    }

    @Test
    fun GIVEN_types_without_composables_WHEN_linted_THEN_reports_nothing() {
        val code = """
            data class SoftEdge(val edge: Float)

            class Fade {
                fun render() = Unit
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }
}

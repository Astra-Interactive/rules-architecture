@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.ordering.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.test.lint
import dev.detekt.test.utils.compileContentForTest
import dev.detekt.test.utils.compileForTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertEquals

internal class TopLevelConstantTest {
    private val rule = TopLevelConstant(Config.empty)

    @Test
    fun GIVEN_constant_above_class_using_it_WHEN_linted_THEN_reports_it() {
        val code = """
            private val TICK = 50.milliseconds

            class Ticker {
                fun tick() = TICK
            }
        """.trimIndent()

        assertEquals(
            listOf(
                "Move the constant 'TICK' to the companion object of the type that uses it: " +
                    "a file that declares a type holds no top-level constant."
            ),
            rule.lint(code).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_several_constants_above_one_class_WHEN_linted_THEN_reports_each_in_file_order() {
        val code = """
            const val LIMIT = 10
            internal const val NAME = "x"
            private const val DERIVED = LIMIT * 2
            private val PATTERN = "[a-z]+".toRegex()
            private val OFFSET = -1
            private val ENABLED = true

            class Ticker {
                fun tick() = LIMIT
            }
        """.trimIndent()
        val names = listOf(
            "LIMIT",
            "NAME",
            "DERIVED",
            "PATTERN",
            "OFFSET",
            "ENABLED"
        )

        assertEquals(
            names.map { name ->
                "Move the constant '$name' to the companion object of the type that uses it: " +
                    "a file that declares a type holds no top-level constant."
            },
            rule.lint(code).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_constant_declared_below_class_WHEN_linted_THEN_reports_it() {
        val code = """
            class Ticker {
                fun tick() = TICK
            }

            private val TICK = 50.milliseconds
        """.trimIndent()

        assertEquals(
            listOf(
                "Move the constant 'TICK' to the companion object of the type that uses it: " +
                    "a file that declares a type holds no top-level constant."
            ),
            rule.lint(code).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_constant_beside_interface_enum_or_sealed_interface_WHEN_linted_THEN_reports_each() {
        val interfaceCode = """
            private const val LIMIT = 10

            interface Ticker
        """.trimIndent()
        val enumCode = """
            private const val LIMIT = 10

            enum class Speed {
                FAST,
                SLOW
            }
        """.trimIndent()
        val sealedCode = """
            private const val LIMIT = 10

            sealed interface Event {
                data object Start : Event
            }
        """.trimIndent()
        val message = "Move the constant 'LIMIT' to the companion object of the type that uses it: " +
            "a file that declares a type holds no top-level constant."

        assertEquals(
            listOf(
                message,
                message,
                message
            ),
            listOf(
                interfaceCode,
                enumCode,
                sealedCode
            )
                .flatMap { code -> rule.lint(code) }
                .map(Finding::message)
        )
    }

    @Test
    fun GIVEN_constant_beside_lone_object_WHEN_linted_THEN_reports_it_into_the_object() {
        val code = """
            private const val LIMIT = 10

            object Registry {
                fun size() = LIMIT
            }
        """.trimIndent()

        assertEquals(
            listOf(
                "Move the constant 'LIMIT' into the object 'Registry': " +
                    "a file that declares a type holds no top-level constant."
            ),
            rule.lint(code).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_constant_passed_to_a_variant_of_a_sealed_class_WHEN_linted_THEN_reports_it() {
        val code = """
            private const val SMALL_SIZE = 8

            sealed class Size(val value: Int)

            data object Small : Size(SMALL_SIZE)
        """.trimIndent()

        assertEquals(
            listOf(
                "Move the constant 'SMALL_SIZE' to the companion object of the type that uses it: " +
                    "a file that declares a type holds no top-level constant."
            ),
            rule.lint(code).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_constant_with_call_of_literal_arguments_beside_class_WHEN_linted_THEN_reports_it() {
        val code = """
            private val PADDED = "x".padEnd(4, ' ')

            class Label
        """.trimIndent()

        assertEquals(
            listOf(
                "Move the constant 'PADDED' to the companion object of the type that uses it: " +
                    "a file that declares a type holds no top-level constant."
            ),
            rule.lint(code).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_component_class_with_composable_member_WHEN_linted_THEN_reports_its_constant() {
        val code = """
            private const val ROW_COUNT = 2

            class CartRow : ComponentBase {
                @Composable
                override fun Render() = Unit
            }
        """.trimIndent()

        assertEquals(
            listOf(
                "Move the constant 'ROW_COUNT' to the companion object of the type that uses it: " +
                    "a file that declares a type holds no top-level constant."
            ),
            rule.lint(code).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_test_class_with_top_level_constant_in_test_source_WHEN_linted_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val code = """
            private const val CART_ID = "cart-1"

            internal class CartTest {
                @Test
                fun GIVEN_cart_WHEN_shown_THEN_has_id() = Unit
            }
        """.trimIndent()
        val file = File(directory, "src/test/kotlin/CartTest.kt")
        file.parentFile.mkdirs()
        file.writeText(code)

        assertEquals(
            listOf(
                "Move the constant 'CART_ID' to the companion object of the type that uses it: " +
                    "a file that declares a type holds no top-level constant."
            ),
            rule.lint(compileForTest(file.toPath())).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_extension_file_with_private_constant_WHEN_linted_THEN_reports_it() {
        val code = """
            private const val TICKS_IN_SECOND = 20

            fun Player.playTime(): Int = ticks / TICKS_IN_SECOND
        """.trimIndent()

        assertEquals(
            listOf(
                "Move the constant 'TICKS_IN_SECOND' to the companion object of the type that uses it " +
                    "or that it describes, or make it a local val of the one function that uses it: " +
                    "a file holds no top-level constant."
            ),
            rule.lint(code).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_extension_file_with_internal_constant_for_another_file_WHEN_linted_THEN_reports_it() {
        val code = """
            internal const val MIN_ARENA_HEIGHT = 3

            internal fun ArenaPoints.height(): Int = top - bottom
        """.trimIndent()

        assertEquals(
            listOf(
                "Move the constant 'MIN_ARENA_HEIGHT' to the companion object of the type that uses it " +
                    "or that it describes, or make it a local val of the one function that uses it: " +
                    "a file holds no top-level constant."
            ),
            rule.lint(code).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_test_data_file_without_type_WHEN_linted_THEN_reports_its_constant(
        @TempDir
        directory: File
    ) {
        val code = """
            internal const val VICTIM_DAMAGE = 4.0

            internal fun createDamage(): Double = VICTIM_DAMAGE
        """.trimIndent()
        val file = File(directory, "src/test/kotlin/EntityDamageTestData.kt")
        file.parentFile.mkdirs()
        file.writeText(code)

        assertEquals(
            listOf(
                "Move the constant 'VICTIM_DAMAGE' to the companion object of the type that uses it " +
                    "or that it describes, or make it a local val of the one function that uses it: " +
                    "a file holds no top-level constant."
            ),
            rule.lint(compileForTest(file.toPath())).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_files_of_only_constants_or_a_typealias_WHEN_linted_THEN_reports_each() {
        val constantsCode = """
            const val FIRST = 1
            private val SECOND = 50.milliseconds
        """.trimIndent()
        val typealiasCode = """
            typealias Name = String
            private const val MAX = 3
        """.trimIndent()
        val names = listOf(
            "FIRST",
            "SECOND",
            "MAX"
        )

        assertEquals(
            names.map { name ->
                "Move the constant '$name' to the companion object of the type that uses it " +
                    "or that it describes, or make it a local val of the one function that uses it: " +
                    "a file holds no top-level constant."
            },
            listOf(constantsCode, typealiasCode).flatMap { code -> rule.lint(code) }.map(Finding::message)
        )
    }

    @Test
    fun GIVEN_constants_in_companion_object_object_body_or_function_WHEN_linted_THEN_reports_nothing() {
        val code = """
            class Cart {
                companion object {
                    const val LIMIT = 10
                }
            }

            object Defaults {
                const val NAME = "x"
            }

            fun build(): Int {
                val local = 1
                return local
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_composable_file_without_type_WHEN_linted_THEN_reports_nothing() {
        val code = """
            private const val MAX_ITEMS = 3
            private val CardIn = 400.milliseconds

            @Composable
            fun CardComposable() = Unit
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_actual_constant_in_file_without_type_WHEN_linted_THEN_reports_nothing() {
        val code = """
            actual const val PLATFORM_ID = 1
        """.trimIndent()

        assertEquals(0, rule.lint(compileContentForTest(code, filename = "Platform.android.kt")).size)
    }

    @Test
    fun GIVEN_expect_constant_WHEN_linted_THEN_reports_nothing() {
        val alone = """
            expect const val PLATFORM_ID: Int
        """.trimIndent()
        val beside = """
            expect const val PLATFORM_ID: Int

            class PlatformInfo
        """.trimIndent()

        assertEquals(0, listOf(alone, beside).sumOf { code -> rule.lint(code).size })
    }

    @Test
    fun GIVEN_non_constants_and_local_value_in_file_without_type_WHEN_linted_THEN_reports_nothing() {
        val code = """
            val Ticker.half get() = 2
            private val lazyName by lazy { "x" }
            private var counter = 0
            private val json = Json { }

            fun Player.playTime(): Int {
                val ticksInSecond = 20
                return ticks / ticksInSecond
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_gradle_script_without_type_WHEN_linted_THEN_reports_nothing() {
        val code = """
            val limit = 10

            println(limit)
        """.trimIndent()

        assertEquals(0, rule.lint(compileContentForTest(code, filename = "build.gradle.kts")).size)
    }

    @Test
    fun GIVEN_composable_file_with_constants_WHEN_linted_THEN_reports_nothing() {
        val code = """
            private const val MAX_ITEMS = 3
            private val CardIn = 400.milliseconds

            private object CardDefaults {
                const val ROWS = 2
            }

            @Composable
            fun CardComposable() = Unit

            private const val PREVIEW_TITLE = "x"
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_properties_that_are_not_constants_beside_class_WHEN_linted_THEN_reports_nothing() {
        val code = """
            class Ticker

            val Ticker.half get() = 2
            val now: Long get() = 1
            private val lazyName by lazy { "x" }
            private var counter = 0
            private val serializer = CartSerializer()
            private val LocalCart = compositionLocalOf { 1 }
            private val json = Json { }
            private val state = MutableStateFlow(0)
            private val label = "${'$'}prefix-x"
            private val sum = 1 + 2
            private val chained = 1.minutes.inWholeSeconds
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_literal_followed_by_lambda_or_non_literal_call_WHEN_linted_THEN_reports_nothing() {
        val code = """
            class Cart

            private val state = "x".let { value -> MutableStateFlow(value) }
            private val logger = "cart".toLogger(loggerFactory)
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_actual_constants_in_platform_file_WHEN_linted_THEN_reports_nothing() {
        val code = """
            actual val PLATFORM = "android"
            actual const val PLATFORM_ID = 1

            class PlatformInfo
        """.trimIndent()

        assertEquals(0, rule.lint(compileContentForTest(code, filename = "Platform.android.kt")).size)
    }

    @Test
    fun GIVEN_constant_passed_to_enum_entry_WHEN_linted_THEN_reports_nothing() {
        val code = """
            private val FAST_TICK = 50.milliseconds

            enum class Speed(val tick: Duration) {
                FAST(FAST_TICK)
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_enum_entry_constant_beside_unused_constant_WHEN_linted_THEN_reports_only_the_unused() {
        val code = """
            private val FAST_TICK = 50.milliseconds
            private const val LIMIT = 3

            enum class Speed(val tick: Duration) {
                FAST(FAST_TICK)
            }
        """.trimIndent()

        assertEquals(
            listOf(
                "Move the constant 'LIMIT' to the companion object of the type that uses it: " +
                    "a file that declares a type holds no top-level constant."
            ),
            rule.lint(code).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_constant_passed_to_the_supertype_of_a_lone_object_WHEN_linted_THEN_reports_nothing() {
        val code = """
            private const val NAME = "x"

            object Registry : Base(NAME)
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_gradle_script_with_top_level_val_WHEN_linted_THEN_reports_nothing() {
        val code = """
            val limit = 10

            class Config

            println(limit)
        """.trimIndent()

        assertEquals(0, rule.lint(compileContentForTest(code, filename = "build.gradle.kts")).size)
    }
}

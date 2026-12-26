@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.declaration.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.test.TestConfig
import dev.detekt.test.lint
import dev.detekt.test.utils.compileForTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.core.unit.util.encode
import java.io.File
import kotlin.test.assertEquals

internal class TestSeamTest {
    private val rule = TestSeam(Config.empty)

    @Test
    fun GIVEN_function_typed_constructor_parameters_WHEN_linted_THEN_reports_each() {
        val code = """
            class Clockwork(private val now: () -> Instant)

            class Loader(val fetch: suspend (String) -> Result<Int>, val tag: String)

            class Maybe(private val block: ((Int) -> Unit)?)

            class Scaled(private val scale: Int.() -> Int)

            class Secondary {
                constructor(now: () -> Instant)
            }
        """.trimIndent()

        val findings = rule.lint(code)

        assertEquals(5, findings.size)
        assertEquals(
            "The constructor parameter 'now' is a function type: inject the behaviour it stands for as a " +
                "dependency (a clock, a client, a repository), not as a lambda that exists so a test can replace it.",
            findings.first().message
        )
    }

    @Test
    fun GIVEN_visible_for_testing_members_WHEN_linted_THEN_reports_each_annotation() {
        val code = """
            class Cache {
                @VisibleForTesting
                internal fun reach(): Int = 1

                @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
                val size: Int = 1

                @androidx.annotation.VisibleForTesting internal var raw: Int = 0
            }

            @VisibleForTesting
            class Exposed
        """.trimIndent()

        val findings = rule.lint(code)

        assertEquals(4, findings.size)
        assertEquals(
            "@VisibleForTesting widens a member only so a test can reach it: keep it private and check the " +
                "behaviour through the public API, or on the platform that runs the path.",
            findings.first().message
        )
    }

    @Test
    fun GIVEN_dependencies_slots_names_and_plain_functions_WHEN_linted_THEN_reports_nothing() {
        val code = """
            class Plain(private val clock: Clock, private val repository: OrderRepository)

            class Slot(val content: @Composable () -> Unit)

            class Output(private val onClose: () -> Unit)

            interface Checkout {
                fun interface Factory {
                    operator fun invoke(order: OrderId): Checkout
                }
            }

            class Debounced(private val factory: Checkout.Factory) {
                fun run(block: () -> Unit) = block()
            }

            class Marker(private val ordinal: Int) {
                @Suppress("unused")
                internal fun reach(): Int = ordinal
            }
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_external_classes_WHEN_linted_THEN_reports_nothing() {
        val code = """
            external class ResizeObserver(callback: (Array<ResizeObserverEntry>) -> Unit)

            external class Worker {
                constructor(handler: (String) -> Unit)
            }
        """.trimIndent()

        assertEquals(emptyList<String>(), rule.lint(code).map(Finding::message))
    }

    @Test
    fun GIVEN_classes_nested_in_external_declarations_WHEN_linted_THEN_reports_nothing() {
        val code = """
            external class Observers {
                class Resize(callback: (Int) -> Unit)
            }

            external object Platform {
                class Loader {
                    class Task(executor: ((Int) -> Unit) -> Unit)
                }
            }

            external interface Streams {
                class Reader(source: () -> String)
            }
        """.trimIndent()

        assertEquals(emptyList<String>(), rule.lint(code).map(Finding::message))
    }

    @Test
    fun GIVEN_ordinary_class_beside_external_declarations_WHEN_linted_THEN_reports_only_the_ordinary() {
        val code = """
            external class ResizeObserver(callback: (Int) -> Unit)

            external fun requestFrame(callback: (Double) -> Unit): Int

            class Clockwork(private val now: () -> Instant)
        """.trimIndent()

        assertEquals(
            listOf(
                "The constructor parameter 'now' is a function type: inject the behaviour it stands for as a " +
                    "dependency (a clock, a client, a repository), " +
                    "not as a lambda that exists so a test can replace it."
            ),
            rule.lint(code).map(Finding::message)
        )
    }

    @Test
    fun GIVEN_test_sources_WHEN_linted_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val testFile = File(directory, "src/test/kotlin/x/FakeClock.kt")
        testFile.parentFile.mkdirs()
        testFile.writeText(
            """
                class FakeClock(private val now: () -> Long) {
                    @VisibleForTesting
                    fun reach(): Long = now()
                }
            """.trimIndent()
        )

        assertEquals(0, rule.lint(compileForTest(testFile.toPath())).map(Finding::message).size)
    }

    @Test
    @Suppress("AnonymousTuple")
    fun GIVEN_published_library_WHEN_linted_THEN_allows_constructor_lambdas_but_still_reports_visible_for_testing() {
        val published = UnitContext(
            kind = UnitKind.IMPL,
            publishedLibrary = true,
            technologyWords = emptySet(),
            compilations = emptyList()
        )
        val unpublished = published.copy(publishedLibrary = false)
        val code = """
            class Clockwork(private val now: () -> Long) {
                @VisibleForTesting
                internal fun reach(): Long = now()
            }
        """.trimIndent()

        val publishedFindings = TestSeam(TestConfig("unitContext" to published.encode())).lint(code)
        val unpublishedFindings = TestSeam(TestConfig("unitContext" to unpublished.encode())).lint(code)

        assertEquals(1, publishedFindings.size)
        assertEquals(
            "@VisibleForTesting widens a member only so a test can reach it: keep it private and check " +
                "the behaviour through the public API, or on the platform that runs the path.",
            publishedFindings.single().message
        )
        assertEquals(2, unpublishedFindings.size)
    }
}

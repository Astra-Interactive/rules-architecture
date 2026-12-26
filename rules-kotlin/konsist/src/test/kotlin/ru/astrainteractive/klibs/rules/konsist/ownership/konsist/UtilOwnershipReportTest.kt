@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.ownership.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.ownership.model.OwnershipUnit
import java.io.File
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class UtilOwnershipReportTest {
    @TempDir
    lateinit var root: File

    private fun unit(path: String, kind: UnitKind, published: Boolean = false): OwnershipUnit {
        val directory = File(root, path.replace(':', '/').trimStart('/'))
        val main = mapOf("main" to setOf(File(directory, "src/main/kotlin").absolutePath))
        val test = mapOf("test" to setOf(File(directory, "src/test/kotlin").absolutePath))
        val fixtures = mapOf("testFixtures" to setOf(File(directory, "src/testFixtures/kotlin").absolutePath))
        val context = UnitContext(
            kind,
            published,
            emptySet(),
            listOf(
                UnitContext.Compilation(
                    "main",
                    main,
                    false,
                    null,
                    emptySet()
                ),
                UnitContext.Compilation(
                    "test",
                    test,
                    true,
                    null,
                    emptySet()
                ),
                UnitContext.Compilation(
                    "testFixtures",
                    fixtures,
                    true,
                    null,
                    emptySet()
                )
            )
        )
        return OwnershipUnit(
            path,
            directory,
            context
        )
    }

    private fun OwnershipUnit.write(name: String, text: String, sourceSet: String = "main") {
        val file = File(directory, "src/$sourceSet/kotlin/$name.kt")
        file.parentFile.mkdirs()
        file.writeText(text.trimIndent())
    }

    private fun candidate(name: String, user: String): String {
        return "UTIL CANDIDATE $name: only $user uses it — check: a step of that class → its private member; " +
            "a general operation → stays in util (arch-package.md, Files)"
    }

    @Test
    fun GIVEN_util_extension_used_by_one_class_WHEN_rendered_THEN_reports_the_class_as_the_candidate_owner() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        val jda = unit(":voice:jda", UnitKind.IMPL)
        impl.write("StringExt", "package x.util\nfun String.toSlug(): String = this")
        jda.write(
            "Caller",
            """
            package y
            import x.util.toSlug
            class Caller { fun run(value: String) = value.toSlug() }
            """
        )

        val report = KonsistOwnershipReport().render(listOf(impl, jda))

        assertContains(report, candidate("x.util.toSlug", "y.Caller"))
        assertContains(report, "USER :voice:jda src/main/kotlin/Caller.kt:3 (y.Caller)")
    }

    @Test
    fun GIVEN_use_inside_a_nested_class_and_an_object_WHEN_rendered_THEN_names_the_top_level_holder() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write(
            "StringExt",
            """
            package x.util
            fun String.toSlug(): String = this
            fun String.toTitle(): String = this
            """
        )
        impl.write(
            "Registry",
            """
            package y
            import x.util.toSlug
            object Registry { class Inner { fun run(value: String) = value.toSlug() } }
            """
        )
        impl.write(
            "Titles",
            """
            package y
            import x.util.toTitle
            class Outer { object Nested { val title = "a".toTitle() } }
            """
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(report, candidate("x.util.toSlug", "y.Registry"))
        assertContains(report, candidate("x.util.toTitle", "y.Outer"))
    }

    @Test
    fun GIVEN_use_from_top_level_functions_and_two_classes_of_one_file_WHEN_rendered_THEN_names_the_file() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write("StringExt", "package x.util\nfun String.toSlug(): String = this")
        impl.write(
            "Run",
            """
            package y
            import x.util.toSlug
            fun run(value: String) = value.toSlug()
            class First { fun run(value: String) = value.toSlug() }
            class Second { fun run(value: String) = value.toSlug() }
            """
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(report, candidate("x.util.toSlug", ":voice:impl src/main/kotlin/Run.kt"))
    }

    @Test
    fun GIVEN_use_in_two_files_WHEN_rendered_THEN_retains_the_function() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        val jda = unit(":voice:jda", UnitKind.IMPL)
        impl.write("StringExt", "package x.util\nfun String.toSlug(): String = this")
        impl.write(
            "Caller",
            "package y\nimport x.util.toSlug\nclass Caller { fun run(value: String) = value.toSlug() }"
        )
        jda.write(
            "Caller",
            "package z\nimport x.util.toSlug\nclass Other { fun run(value: String) = value.toSlug() }"
        )

        val report = KonsistOwnershipReport().render(listOf(impl, jda))

        assertContains(
            report,
            "UTIL RETAIN x.util.toSlug: 2 files use it (:voice:impl src/main/kotlin/Caller.kt, " +
                ":voice:jda src/main/kotlin/Caller.kt)"
        )
        assertFalse(report.contains("UTIL CANDIDATE"))
    }

    @Test
    fun GIVEN_no_production_use_WHEN_rendered_THEN_reports_unknown_and_ignores_tests_and_self_calls() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write(
            "StringExt",
            """
            package x.util
            fun String.toSlug(): String = this
            fun Int.countDown(): Int = if (this > 0) (this - 1).countDown() else 0
            """
        )
        impl.write(
            "CallerTest",
            """
            package x.util
            class CallerTest { fun run() = "a".toSlug() }
            """.trimIndent(),
            "test"
        )
        impl.write(
            "CallerFixture",
            """
            package x.util
            class CallerFixture { fun run() = "a".toSlug() }
            """.trimIndent(),
            "testFixtures"
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(
            report,
            "UTIL UNKNOWN x.util.toSlug: no production user found; this does not prove unused code"
        )
        assertContains(
            report,
            "UTIL UNKNOWN x.util.countDown: no production user found; this does not prove unused code"
        )
    }

    @Test
    fun GIVEN_overloads_in_two_files_WHEN_rendered_THEN_reports_one_uncertain_entry() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write("StringExt", "package x.util\nfun String.label(): String = this")
        impl.write("IntExt", "package x.util\nfun Int.label(): String = toString()")
        impl.write(
            "Caller",
            "package y\nimport x.util.label\nclass Caller { fun run() = 1.label() }"
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertEquals(1, Regex("UTIL UNCERTAIN x.util.label").findAll(report).count())
        assertContains(
            report,
            "UTIL UNCERTAIN x.util.label: overloads, an ambiguous name or an operator, infix or delegate form; " +
                "inspect before deciding placement"
        )
    }

    @Test
    fun GIVEN_expect_and_actual_declarations_of_one_extension_WHEN_rendered_THEN_counts_them_as_one_member() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write("StringExt", "package x.util\nexpect fun String.toSlug(): String")
        impl.write("StringExtJvm", "package x.util\nactual fun String.toSlug(): String = this")
        impl.write("StringExtIos", "package x.util\nactual fun String.toSlug(): String = this")
        impl.write(
            "Caller",
            """
            package y
            import x.util.toSlug
            class Caller { fun run(value: String) = value.toSlug() }
            """
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(report, candidate("x.util.toSlug", "y.Caller"))
        assertFalse(report.contains("UTIL UNCERTAIN"))
    }

    @Test
    fun GIVEN_expect_and_actual_next_to_a_real_overload_WHEN_rendered_THEN_reports_it_uncertain() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write("StringExt", "package x.util\nexpect fun String.toSlug(): String")
        impl.write("StringExtJvm", "package x.util\nactual fun String.toSlug(): String = this")
        impl.write("IntExt", "package x.util\nfun Int.toSlug(): String = toString()")
        impl.write(
            "Caller",
            """
            package y
            import x.util.toSlug
            class Caller { fun run(value: String) = value.toSlug() }
            """
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(report, "UTIL UNCERTAIN x.util.toSlug")
    }

    @Test
    fun GIVEN_actual_declarations_without_the_expect_WHEN_rendered_THEN_reports_them_uncertain() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write("StringExtJvm", "package x.util\nactual fun String.toSlug(): String = this")
        impl.write("StringExtIos", "package x.util\nactual fun String.toSlug(): String = this")

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(report, "UTIL UNCERTAIN x.util.toSlug")
    }

    @Test
    fun GIVEN_util_package_with_a_sub_package_WHEN_rendered_THEN_judges_it_by_the_placement_of_the_checks() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write("StringExt", "package x.util.text\nfun String.toSlug(): String = this")
        impl.write(
            "Caller",
            """
            package y
            import x.util.text.toSlug
            class Caller { fun run(value: String) = value.toSlug() }
            """
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(report, candidate("x.util.text.toSlug", "y.Caller"))
    }

    @Test
    fun GIVEN_util_package_below_a_composable_package_WHEN_rendered_THEN_it_is_not_a_util_by_placement() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write("StringExt", "package x.composable.util\nfun String.toSlug(): String = this")
        impl.write(
            "Caller",
            """
            package y
            import x.composable.util.toSlug
            class Caller { fun run(value: String) = value.toSlug() }
            """
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertFalse(report.contains("UTIL"))
    }

    @Test
    fun GIVEN_operator_and_infix_util_functions_without_users_WHEN_rendered_THEN_reports_them_uncertain() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write(
            "MoneyExt",
            """
            package x.util
            operator fun Money.plus(other: Money): Money = this
            infix fun Int.pow(exponent: Int): Int = this
            """
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(report, "UTIL UNCERTAIN x.util.plus")
        assertContains(report, "UTIL UNCERTAIN x.util.pow")
    }

    @Test
    fun GIVEN_same_name_in_two_wildcard_imported_util_packages_WHEN_rendered_THEN_reports_both_uncertain() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write("StringExt", "package x.util\nfun String.toSlug(): String = this")
        impl.write("OtherExt", "package z.util\nfun String.toSlug(): String = this")
        impl.write(
            "Caller",
            """
            package y
            import x.util.*
            import z.util.*
            class Caller { fun run(value: String) = value.toSlug() }
            """
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(report, "UTIL UNCERTAIN x.util.toSlug")
        assertContains(report, "UTIL UNCERTAIN z.util.toSlug")
    }

    @Test
    fun GIVEN_published_library_unit_WHEN_rendered_THEN_public_util_is_external_and_internal_util_is_judged() {
        val impl = unit(":voice:impl", UnitKind.IMPL, published = true)
        impl.write(
            "StringExt",
            """
            package x.util
            fun String.toSlug(): String = this
            internal fun String.toId(): String = this
            """
        )
        impl.write(
            "Caller",
            """
            package y
            import x.util.toId
            import x.util.toSlug
            class Caller { fun run(value: String) = value.toSlug() + value.toId() }
            """
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(
            report,
            "UTIL EXTERNAL x.util.toSlug: public declaration of a published library; external users are not visible " +
                "in this build"
        )
        assertContains(report, candidate("x.util.toId", "y.Caller"))
    }

    @Test
    fun GIVEN_wiring_among_the_users_WHEN_rendered_THEN_di_is_not_counted_as_a_user() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write(
            "StringExt",
            """
            package x.util
            fun String.toSlug(): String = this
            fun String.toId(): String = this
            """
        )
        impl.write(
            "SlugModule",
            """
            package y.di
            import x.util.toSlug
            class SlugModule { val slug = "a".toSlug() }
            """.trimIndent()
        )
        impl.write(
            "IdModule",
            """
            package y.di
            import x.util.toId
            class IdModule { val id = "a".toId() }
            """.trimIndent()
        )
        impl.write(
            "IdCaller",
            "package y\nimport x.util.toId\nclass IdCaller { fun run(value: String) = value.toId() }"
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(
            report,
            "UTIL UNKNOWN x.util.toSlug: no production user found; this does not prove unused code"
        )
        assertContains(report, candidate("x.util.toId", "y.IdCaller"))
        assertFalse(report.contains("IdModule"))
    }

    @Test
    fun GIVEN_util_function_used_through_other_util_functions_WHEN_rendered_THEN_follows_them_to_the_real_users() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write(
            "StringExt",
            """
            package x.util
            fun String.toSlug(): String = trimHelper()
            private fun String.trimHelper(): String = this
            fun String.toTitle(): String = toSlug()
            fun String.toTag(): String = toSlug()
            """
        )
        impl.write(
            "Caller",
            """
            package y
            import x.util.toTitle
            class Caller { fun run(value: String) = value.toTitle() }
            """
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(report, candidate("x.util.toSlug", "y.Caller"))
        assertContains(report, candidate("x.util.toTitle", "y.Caller"))
        assertContains(report, "UTIL UNKNOWN x.util.toTag")
        assertFalse(report.contains("trimHelper"))
    }

    @Test
    fun GIVEN_extension_property_constants_and_plain_properties_in_util_WHEN_rendered_THEN_lists_only_the_extension() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write(
            "StringExt",
            """
            package x.util
            const val MAX_LENGTH = 3
            val DEFAULT = listOf(1)
            val String.slug: String get() = this
            """
        )
        impl.write(
            "Caller",
            """
            package y
            import x.util.slug
            class Caller { fun run(value: String) = value.slug }
            """
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(report, candidate("x.util.slug", "y.Caller"))
        assertFalse(report.contains("UTIL RETAIN x.util.MAX_LENGTH"))
        assertFalse(report.contains("UTIL UNKNOWN x.util.MAX_LENGTH"))
        assertFalse(report.contains("UTIL UNKNOWN x.util.DEFAULT"))
    }

    @Test
    fun GIVEN_util_section_WHEN_rendered_THEN_states_that_it_is_advisory_and_what_counts_as_a_user() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write("StringExt", "package x.util\nfun String.toSlug(): String = this")

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertContains(report, "UTIL OWNERSHIP — advisory, not architecture violations; nothing is moved.")
        assertContains(
            report,
            "Users are production sources only: tests, testFixtures and di wiring do not count."
        )
    }

    @Test
    fun GIVEN_only_a_class_and_an_alias_in_util_WHEN_rendered_THEN_adds_no_util_section() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write("Types", "package x.util\nclass Local\ntypealias Slug = String")

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertFalse(report.contains("UTIL"))
    }

    @Test
    fun GIVEN_no_util_package_WHEN_rendered_THEN_adds_no_util_section() {
        val impl = unit(":voice:impl", UnitKind.IMPL)
        impl.write(
            "Local",
            """
            package x.model
            class Local
            fun Local.describe(): String = ""
            """.trimIndent()
        )

        val report = KonsistOwnershipReport().render(listOf(impl))

        assertFalse(report.contains("UTIL"))
    }
}

@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.declaration.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import java.io.File
import kotlin.test.assertEquals

internal class EntityContractTest {

    @Test
    fun GIVEN_api_interface_named_like_a_model_class_of_its_concept_WHEN_checked_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.jail.model/Jail.kt", "data class Jail(val name: String)")
            .main("x.jail.model/JailInmate.kt", "enum class JailInmate { FREE }")
            .main("x.jail.api/Jail.kt", "interface Jail { fun name(): String }")
            .main("x.jail.api/JailInmate.kt", "interface JailInmate")
            .load(UnitKind.CONTEXT, rootPackage = "x")

        val violations = EntityContract().check(sources)

        assertEquals(
            listOf(
                "Jail",
                "JailInmate"
            ),
            violations.map(Violation::subject).sorted()
        )
        assertEquals(
            "Remove the interface Jail: an entity gets no interface, the model class Jail of the same concept " +
                "is the type (domain-shape.md, Entity interface).",
            violations.first { violation -> violation.subject == "Jail" }.message
        )
    }

    @Test
    fun GIVEN_repository_read_only_model_interface_or_other_concept_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.jail.model/Jail.kt", "data class Jail(val name: String)")
            .main("x.jail.model/Named.kt", "interface Named { val name: String }")
            .main("x.jail.api/JailRepository.kt", "interface JailRepository")
            .main("x.jail.api/Named.kt", "interface Named")
            .main("x.prison.api/Jail.kt", "interface Jail")
            .main("x.page.model/Page.kt", "interface Page<T> { val total: Long }")
            .load(UnitKind.CONTEXT, rootPackage = "x")

        assertEquals(emptyList(), EntityContract().check(sources))
    }
}

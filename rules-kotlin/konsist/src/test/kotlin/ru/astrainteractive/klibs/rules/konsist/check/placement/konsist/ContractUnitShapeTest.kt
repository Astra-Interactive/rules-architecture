@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import java.io.File
import kotlin.test.assertEquals

internal class ContractUnitShapeTest {

    @Test
    fun GIVEN_contract_unit_with_behaviour_and_plain_types_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.dictionary.contract/DictionaryResponse.kt",
                """
                import kotlinx.serialization.Serializable

                @Serializable
                data class DictionaryResponse(val id: Long) {
                    fun isEmpty(): Boolean = id == 0L
                }

                data class DictionaryRequest(val name: String)

                interface DictionaryRoute

                fun format(response: DictionaryResponse): String {
                    return response.id.toString()
                }
                """
            )
            .load(UnitKind.API, rootPackage = "x.dictionary.contract", unitPath = ":dictionary:contract")

        assertEquals(
            listOf(
                "DictionaryRequest",
                "DictionaryRoute",
                "format",
                "isEmpty"
            ),
            ContractUnitShape().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_contract_unit_of_wire_types_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.dictionary.contract/DictionaryRoutes.kt",
                """
                import kotlinx.serialization.Serializable

                object DictionaryRoutes {
                    const val ROOT = "/dictionary"

                    fun byId(id: Long): String = "${'$'}ROOT/${'$'}id"
                }

                enum class DictionaryKind { WORDS }

                @Serializable
                sealed interface DictionaryEvent {
                    fun describe(): String
                }
                """
            )
            .load(UnitKind.API, rootPackage = "x.dictionary.contract", unitPath = ":dictionary:contract")

        assertEquals(emptyList(), ContractUnitShape().check(sources))
    }

    @Test
    fun GIVEN_ordinary_api_unit_WHEN_checked_THEN_skips_contract_wire_type_restrictions(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.dictionary.api.word.api/WordRepository.kt",
                """
                interface WordRepository
                """
            )
            .load(UnitKind.API, rootPackage = "x.dictionary.api", unitPath = ":dictionary:api")

        assertEquals(emptyList(), ContractUnitShape().check(sources))
    }

    @Test
    fun GIVEN_api_unit_without_path_WHEN_checked_THEN_skips_contract_wire_type_restrictions(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.dictionary.api.word.api/WordRepository.kt",
                """
                interface WordRepository
                """
            )
            .load(UnitKind.API, rootPackage = "x.dictionary.api", unitPath = null)

        assertEquals(emptyList(), ContractUnitShape().check(sources))
    }
}

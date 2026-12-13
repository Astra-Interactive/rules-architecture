@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.direction.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import java.io.File
import kotlin.test.assertEquals

internal class KindImportDirectionFactoryTest {
    private fun SourceTree.withPlanContract(): SourceTree {
        return main("x.plan.api/PlanApi.kt", "interface PlanApi")
    }

    private fun check(tree: SourceTree): List<String> {
        val sources: UnitSources = tree.load(UnitKind.API, rootPackage = "x")
        return KindImportDirection().check(sources).map(Violation::subject)
    }

    @Test
    fun GIVEN_nested_factory_taking_another_contract_WHEN_checked_THEN_accepts_it_as_a_runtime_parameter(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .withPlanContract()
            .main(
                "x.offer.api/OfferApi.kt",
                """
                import x.plan.api.PlanApi

                interface OfferApi {
                    fun interface Factory {
                        fun create(plan: PlanApi): OfferApi
                    }
                }
                """
            )

        assertEquals(emptyList(), check(tree))
    }

    @Test
    fun GIVEN_aliased_import_WHEN_used_only_by_the_factory_parameter_THEN_accepts_it(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .withPlanContract()
            .main(
                "x.offer.api/OfferApi.kt",
                """
                import x.plan.api.PlanApi as Plan

                interface OfferApi {
                    fun interface Factory {
                        fun create(plan: Plan): OfferApi
                    }
                }
                """
            )

        assertEquals(emptyList(), check(tree))
    }

    @Test
    fun GIVEN_qualified_reference_WHEN_used_only_by_the_factory_parameter_THEN_accepts_it(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .withPlanContract()
            .main(
                "x.offer.api/OfferApi.kt",
                """
                interface OfferApi {
                    fun interface Factory {
                        fun create(plan: x.plan.api.PlanApi): OfferApi
                    }
                }
                """
            )

        assertEquals(emptyList(), check(tree))
    }

    @Test
    fun GIVEN_ordinary_contract_operation_WHEN_it_uses_another_contract_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .withPlanContract()
            .main(
                "x.offer.api/OfferApi.kt",
                """
                import x.plan.api.PlanApi

                interface OfferApi {
                    fun plan(): PlanApi
                }
                """
            )

        assertEquals(listOf("x.plan.api.PlanApi"), check(tree))
    }

    @Test
    fun GIVEN_type_used_by_the_factory_and_an_ordinary_operation_WHEN_checked_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .withPlanContract()
            .main(
                "x.offer.api/OfferApi.kt",
                """
                import x.plan.api.PlanApi

                interface OfferApi {
                    fun plan(): PlanApi

                    fun interface Factory {
                        fun create(plan: PlanApi): OfferApi
                    }
                }
                """
            )

        assertEquals(listOf("x.plan.api.PlanApi"), check(tree))
    }

    @Test
    fun GIVEN_factory_function_returning_another_type_WHEN_checked_THEN_reports_the_parameter(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .withPlanContract()
            .main(
                "x.offer.api/OfferApi.kt",
                """
                import x.plan.api.PlanApi

                interface OfferApi {
                    fun interface Factory {
                        fun create(plan: PlanApi): String
                    }
                }
                """
            )

        assertEquals(listOf("x.plan.api.PlanApi"), check(tree))
    }

    @Test
    fun GIVEN_nested_interface_that_is_not_a_fun_interface_WHEN_checked_THEN_reports_the_parameter(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .withPlanContract()
            .main(
                "x.offer.api/OfferApi.kt",
                """
                import x.plan.api.PlanApi

                interface OfferApi {
                    interface Factory {
                        fun create(plan: PlanApi): OfferApi
                    }
                }
                """
            )

        assertEquals(listOf("x.plan.api.PlanApi"), check(tree))
    }

    @Test
    fun GIVEN_nested_interface_with_another_name_WHEN_checked_THEN_reports_the_parameter(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .withPlanContract()
            .main(
                "x.offer.api/OfferApi.kt",
                """
                import x.plan.api.PlanApi

                interface OfferApi {
                    fun interface Builder {
                        fun create(plan: PlanApi): OfferApi
                    }
                }
                """
            )

        assertEquals(listOf("x.plan.api.PlanApi"), check(tree))
    }

    @Test
    fun GIVEN_top_level_factory_outside_the_contract_WHEN_checked_THEN_reports_the_parameter(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .withPlanContract()
            .main(
                "x.offer.api/OfferApi.kt",
                """
                import x.plan.api.PlanApi

                interface OfferApi

                fun interface Factory {
                    fun create(plan: PlanApi): OfferApi
                }
                """
            )

        assertEquals(listOf("x.plan.api.PlanApi"), check(tree))
    }

    @Test
    fun GIVEN_wildcard_import_WHEN_factory_takes_another_contract_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .withPlanContract()
            .main(
                "x.offer.api/OfferApi.kt",
                """
                import x.plan.api.*

                interface OfferApi {
                    fun interface Factory {
                        fun create(plan: PlanApi): OfferApi
                    }
                }
                """
            )

        assertEquals(listOf("x.plan.api.*"), check(tree))
    }

    @Test
    fun GIVEN_nested_factory_in_a_model_WHEN_it_takes_a_contract_THEN_keeps_the_model_direction(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .withPlanContract()
            .main(
                "x.offer.model/Offer.kt",
                """
                import x.plan.api.PlanApi

                interface Offer {
                    fun interface Factory {
                        fun create(plan: PlanApi): Offer
                    }
                }
                """
            )

        assertEquals(listOf("x.plan.api.PlanApi"), check(tree))
    }

    @Test
    fun GIVEN_factory_parameter_of_a_non_contract_kind_WHEN_checked_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .main("x.plan.model/Plan.kt", "class Plan")
            .main("x.plan.usecase/LoadPlanUseCase.kt", "class LoadPlanUseCase")
            .main(
                "x.offer.api/OfferApi.kt",
                """
                import x.plan.usecase.LoadPlanUseCase

                interface OfferApi {
                    fun interface Factory {
                        fun create(load: LoadPlanUseCase): OfferApi
                    }
                }
                """
            )

        assertEquals(listOf("x.plan.usecase.LoadPlanUseCase"), check(tree))
    }
}

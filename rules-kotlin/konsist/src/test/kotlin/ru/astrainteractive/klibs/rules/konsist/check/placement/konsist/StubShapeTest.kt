@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import java.io.File
import kotlin.test.assertEquals

internal class StubShapeTest {

    @Test
    fun GIVEN_stub_classes_without_a_contract_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.payment.api.offer.model/Offer.kt", "interface Offer")
            .main("x.payment.api.offer.stub/PlainStubOffer.kt", "class PlainStubOffer")
            .main("x.payment.api.offer.stub/ModelStubOffer.kt", "class ModelStubOffer : Offer")
            .main("x.payment.api.offer.stub/RunnableStubOffer.kt", "class RunnableStubOffer : Runnable")
            .main("x.payment.api.offer.stub/ObjectStubOffer.kt", "object ObjectStubOffer")
            .load(UnitKind.API, rootPackage = "x.payment.api")

        val violations = StubShape().check(sources)

        assertEquals(
            listOf(
                "ModelStubOffer",
                "ObjectStubOffer",
                "PlainStubOffer",
                "RunnableStubOffer"
            ),
            violations.map(Violation::subject).sorted()
        )
        assertEquals(
            "Make PlainStubOffer implement a contract: a class in stub is a stub or preview implementation of an " +
                "interface from an api kind or an api unit (arch-package.md, Concepts and kinds 3).",
            violations.first { violation -> violation.subject == "PlainStubOffer" }.message
        )
    }

    @Test
    fun GIVEN_stub_classes_implementing_a_contract_WHEN_checked_THEN_accepts_each_resolution(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.payment.api.offer.api/OfferRepository.kt", "interface OfferRepository")
            .main("x.payment.api.offer.usecase/LoadOfferUseCase.kt", "interface LoadOfferUseCase")
            .dependency("x.rating.api.vote.api/VoteRepository.kt", "interface VoteRepository")
            .dependency("x.rating.api.vote.api/BallotRepository.kt", "interface BallotRepository")
            .main(
                "x.payment.api.offer.stub",
                "OwnUnitStubOffer.kt",
                """
                import x.payment.api.offer.api.OfferRepository

                class OwnUnitStubOffer : OfferRepository
                """
            )
            .main(
                "x.payment.api.offer.stub",
                "ImportedStubOffer.kt",
                """
                import x.payment.api.offer.usecase.LoadOfferUseCase

                class ImportedStubOffer : LoadOfferUseCase
                """
            )
            .main(
                "x.payment.api.offer.stub",
                "DependencyStubVote.kt",
                """
                import x.rating.api.vote.api.VoteRepository

                class DependencyStubVote : VoteRepository
                """
            )
            .main(
                "x.payment.api.offer.stub",
                "WildcardStubBallot.kt",
                """
                import x.rating.api.vote.api.*

                object WildcardStubBallot : BallotRepository
                """
            )
            .main(
                "x.payment.api.offer.stub",
                "QualifiedStubVote.kt",
                "class QualifiedStubVote : x.rating.api.vote.api.VoteRepository"
            )
            .main(
                "x.payment.api.offer.stub",
                "GenericStubOffer.kt",
                """
                import x.rating.api.vote.api.VoteRepository

                class GenericStubOffer : Runnable, VoteRepository
                """
            )
            .load(UnitKind.API, rootPackage = "x.payment.api")

        assertEquals(emptyList(), StubShape().check(sources))
    }

    @Test
    fun GIVEN_classes_outside_a_stub_kind_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.payment.api.offer.model/Offer.kt", "class Offer")
            .main("x.payment.api.offer.memory/InMemoryOffers.kt", "class InMemoryOffers")
            .main("x.payment.api.offer.stub/StubFormat.kt", "fun format() = Unit")
            .load(UnitKind.API, rootPackage = "x.payment.api")

        assertEquals(emptyList(), StubShape().check(sources))
    }
}

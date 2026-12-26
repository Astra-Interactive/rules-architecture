@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import java.io.File
import kotlin.test.assertEquals

internal class KindShapeRoleKindTest {

    @Test
    fun GIVEN_configured_and_builtin_role_kind_packages_WHEN_checked_THEN_accepts_their_classes_and_objects(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.vote.vote.limiter/VoteCooldownLimiter.kt", "internal class VoteCooldownLimiter")
            .main("x.vote.limiter/RequestLimiter.kt", "internal class RequestLimiter")
            .main("x.vote.vote.policy/DefaultDiscountPolicy.kt", "internal object DefaultDiscountPolicy")
            .main("x.vote.codec/VoteCodec.kt", "internal class VoteCodec")
            .load(
                UnitKind.IMPL,
                rootPackage = "x.vote",
                vocabulary = ROLE_KIND_WORDS
            )

        assertEquals(expected = emptyList(), actual = KindShape().check(sources))
    }

    @Test
    fun GIVEN_role_kind_class_or_object_not_named_by_its_word_WHEN_checked_THEN_reports_only_misnamed_ones(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.vote.vote.limiter/VoteCooldownLimiter.kt",
                """
                internal class VoteCooldownLimiter {
                    private data class Entry(val count: Int)
                }
                """
            )
            .main("x.vote.vote.limiter/CooldownGate.kt", "internal class CooldownGate")
            .main("x.vote.vote.limiter/DefaultGate.kt", "internal object DefaultGate")
            .load(
                UnitKind.IMPL,
                rootPackage = "x.vote",
                vocabulary = ROLE_KIND_WORDS
            )

        assertEquals(
            expected = listOf(
                "Rename CooldownGate so that its name ends with Limiter: a role kind holds the classes and objects " +
                    "its word names.",
                "Rename DefaultGate so that its name ends with Limiter: a role kind holds the classes and objects " +
                    "its word names."
            ),
            actual = KindShape().check(sources).map(Violation::message).sorted()
        )
    }

    @Test
    fun GIVEN_function_interface_and_object_in_a_role_kind_WHEN_checked_THEN_accepts_object_and_rejects_others(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.vote.vote.limiter/VoteCooldownLimiter.kt",
                """
                internal class VoteCooldownLimiter {
                    companion object {
                        const val LIMIT = 3
                    }
                }
                """
            )
            .main("x.vote.vote.limiter/CooldownRules.kt", "internal fun isCoolingDown(): Boolean = false")
            .main("x.vote.vote.limiter/CooldownLimiter.kt", "internal interface CooldownLimiter")
            .main("x.vote.vote.limiter/DefaultLimiter.kt", "internal object DefaultLimiter")
            .load(
                UnitKind.IMPL,
                rootPackage = "x.vote",
                vocabulary = ROLE_KIND_WORDS
            )

        assertEquals(
            expected = listOf(
                "CooldownLimiter: Move CooldownLimiter out of 'vote/limiter': a role kind holds classes and " +
                    "objects only.",
                "isCoolingDown: Move isCoolingDown out of 'vote/limiter': a role kind holds classes and " +
                    "objects only."
            ),
            actual = KindShape()
                .check(sources)
                .map { violation -> "${violation.subject}: ${violation.message}" }
                .sorted()
        )
    }

    @Test
    fun GIVEN_package_named_by_a_word_that_is_not_configured_WHEN_checked_THEN_reports_it_as_a_concept_package(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.gui.api.rating.dispatcher/RatingDispatcher.kt", "internal class RatingDispatcher")
            .load(
                UnitKind.API,
                unitPath = ":gui:api",
                vocabulary = ROLE_KIND_WORDS
            )

        assertEquals(
            expected = listOf(
                "Move RatingDispatcher into a kind package of 'rating/dispatcher': a concept package holds only " +
                    "packages."
            ),
            actual = KindShape().check(sources).map(Violation::message)
        )
    }

    @Test
    fun GIVEN_role_kind_and_decorator_packages_in_an_api_unit_WHEN_checked_THEN_accepts_them(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.payment.api.offer.limiter/OfferRetryLimiter.kt", "class OfferRetryLimiter")
            .main("x.payment.api.offer.policy/OfferPolicy.kt", "object OfferPolicy")
            .main("x.payment.api.offer.decorator/RetryingOfferGateway.kt", "class RetryingOfferGateway")
            .load(
                UnitKind.API,
                rootPackage = "x.payment.api",
                vocabulary = ROLE_KIND_WORDS
            )

        assertEquals(expected = emptyList(), actual = KindShape().check(sources))
    }

    private companion object {
        val ROLE_KIND_WORDS = SourceTree.NO_PROJECT_WORDS.copy(roleKinds = setOf("limiter"))
    }
}

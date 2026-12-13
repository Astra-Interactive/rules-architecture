@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.declaration.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import java.io.File
import kotlin.test.assertEquals

internal class StatePlacementTest {

    @Test
    fun GIVEN_screen_state_data_classes_outside_model_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.checkout.viewmodel/CheckoutViewModel.kt", "class CheckoutViewModel")
            .main("x.checkout.viewmodel/CheckoutState.kt", "data class CheckoutState(val stage: Int)")
            .main("x.checkout.component/ReceiptState.kt", "internal data class ReceiptState(val total: Int)")
            .main("x.checkout.feature/PayState.kt", "data class PayState(val busy: Boolean)")
            .main("x.checkout.util/DiscountState.kt", "data class DiscountState(val percent: Int)")
            .load(UnitKind.CONTEXT, rootPackage = "x")

        val violations = StatePlacement().check(sources)

        assertEquals(
            listOf(
                "CheckoutState",
                "DiscountState",
                "PayState",
                "ReceiptState"
            ),
            violations.map(Violation::subject).sorted()
        )
        assertEquals(
            "Move CheckoutState to the model kind of its level, its own file: the view or the menu reads the state " +
                "of a screen, so it is returned to another class (arch-package.kt.md, What goes in one file).",
            violations.first { violation -> violation.subject == "CheckoutState" }.message
        )
    }

    @Test
    fun GIVEN_state_types_that_are_no_screen_state_or_sit_in_model_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.checkout.model/CheckoutState.kt", "data class CheckoutState(val stage: Int)")
            .main("x.checkout.model/ReceiptState.kt", "sealed interface ReceiptState")
            .main("x.checkout.viewmodel/PayState.kt", "sealed interface PayState")
            .main(
                "x.checkout.viewmodel/CheckoutViewModel.kt",
                "class CheckoutViewModel {\n    data class InnerState(val a: Int)\n}"
            )
            .main("x.checkout.viewmodel/State.kt", "data class State(val a: Int)")
            .main("x.checkout.viewmodel/Checkout.kt", "data class Checkout(val a: Int)")
            .main("x.checkout.viewmodel/CheckoutStateHolder.kt", "data class CheckoutStateHolder(val a: Int)")
            .load(UnitKind.CONTEXT, rootPackage = "x")

        assertEquals(emptyList(), StatePlacement().check(sources))
    }
}

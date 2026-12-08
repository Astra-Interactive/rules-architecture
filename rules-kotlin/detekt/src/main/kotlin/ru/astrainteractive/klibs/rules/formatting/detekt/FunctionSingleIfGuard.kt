package ru.astrainteractive.klibs.rules.formatting.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtNamedFunction
import ru.astrainteractive.klibs.rules.detekt.util.findWrappingIf

/**
 * Reports a function whose block body is one `if` without `else` around two or more statements: the condition is
 * inverted into a guard, `if (!condition) return`, and the body follows it. It is the function-body twin of
 * `LambdaSingleIfGuard` and judges the shape the same way: an `if` around one statement stays as it is, since the
 * guard would only add lines, and an expression body is not a block.
 */
internal class FunctionSingleIfGuard(config: Config) : Rule(config, DESCRIPTION) {

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        val statement = function.bodyBlockExpression?.findWrappingIf() ?: return
        val message = "Invert the condition into a guard, 'if (!condition) return', and put the body after it: a " +
            "function whose whole body is one if is a guard (expression-layout.kt.md, Guards in functions)."
        report(Finding(Entity.from(statement), message))
    }

    private companion object {
        const val DESCRIPTION = "A function whose whole body is one if around several statements is a guard."
    }
}

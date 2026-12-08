package ru.astrainteractive.klibs.rules.naming.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.psi.KtCatchClause
import org.jetbrains.kotlin.psi.KtFunction
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.psiUtil.parents

/**
 * Reports a `catch` parameter, a lambda parameter and a function parameter that holds a `Throwable` (its type is
 * `Throwable` or a subtype, nullable included) and is not named `t`. A name keeps its role instead where `t` is
 * already taken in the scope (an enclosing `catch (t: …)`, a lambda or function with a parameter `t`: the second
 * throwable is `cause`, `ioException`), for `_`, and for a parameter of an `override`, which keeps its supertype's
 * name. A lambda parameter is judged by its resolved type, so an unresolved one is not reported; a constructor
 * parameter, a field and a local `val` are not judged.
 */
internal class ThrowableName(config: Config) : Rule(config, DESCRIPTION), RequiresAnalysisApi {

    private fun KaSession.isThrowable(type: KaType): Boolean {
        val types = sequenceOf(type).plus(type.allSupertypes)
        return types.any { candidate -> (candidate as? KaClassType)?.classId == StandardClassIds.Throwable }
    }

    private fun check(parameter: KtParameter, isCatchParameter: Boolean) {
        val name = parameter.name ?: return
        if (name == NAME || name == UNDERSCORE) return
        if (!isCatchParameter && !analyze(parameter) { isThrowable(parameter.symbol.returnType) }) return
        val isNameTaken = parameter.parents.any { scope ->
            when (scope) {
                is KtCatchClause -> scope.catchParameter?.name == NAME
                is KtFunction -> scope.valueParameters.any { sibling -> sibling.name == NAME }
                else -> false
            }
        }
        if (isNameTaken) return
        val message = "Rename the Throwable '$name' to 't': a Throwable is the one short name, a descriptive name " +
            "stays only for a second throwable in the scope (cause, ioException) and for an override's parameter."
        report(Finding(Entity.from(parameter), message))
    }

    override fun visitCatchSection(catchClause: KtCatchClause) {
        super.visitCatchSection(catchClause)
        val parameter = catchClause.catchParameter ?: return
        check(parameter, isCatchParameter = true)
    }

    override fun visitLambdaExpression(lambdaExpression: KtLambdaExpression) {
        super.visitLambdaExpression(lambdaExpression)
        lambdaExpression.valueParameters.forEach { parameter -> check(parameter, isCatchParameter = false) }
    }

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        if (function.hasModifier(KtTokens.OVERRIDE_KEYWORD)) return
        function.valueParameters.forEach { parameter -> check(parameter, isCatchParameter = false) }
    }

    private companion object {
        const val NAME = "t"
        const val UNDERSCORE = "_"
        const val DESCRIPTION = "A Throwable is named t."
    }
}

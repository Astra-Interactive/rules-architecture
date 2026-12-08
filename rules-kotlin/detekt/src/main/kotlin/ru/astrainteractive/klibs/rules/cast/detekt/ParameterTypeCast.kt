package ru.astrainteractive.klibs.rules.cast.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.symbols.KaClassSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolModality
import org.jetbrains.kotlin.analysis.api.types.symbol
import org.jetbrains.kotlin.idea.references.mainReference
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.psi.KtBinaryExpressionWithTypeRHS
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtIsExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtPsiUtil
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.kotlin.psi.KtWhenConditionIsPattern
import org.jetbrains.kotlin.psi.KtWhenExpression
import org.jetbrains.kotlin.psi.psiUtil.getStrictParentOfType
import ru.astrainteractive.klibs.rules.detekt.util.isClassOrSubclassOf

/**
 * Reports a check of a function's own parameter against a type, `is`, `!is`, `as`, `as?` or `tryCast<T>()`, inside
 * the function: the signature should ask for the exact type, since a failed check silently changes the behaviour
 * instead of failing to compile. The checked name must resolve to a value parameter of a named function, a lambda,
 * constructor or `catch` parameter, a property and a local are not judged. Not reported: a parameter of a sealed
 * type, whose variants are all known; a `Throwable` or any subtype, which is mapped to domain errors; a check that
 * does not narrow the type, such as `is` on a nullable parameter to test for null; a parameter of an `override`,
 * whose signature the supertype fixes (`equals(other: Any?)`).
 */
internal class ParameterTypeCast(config: Config) : Rule(config, DESCRIPTION), RequiresAnalysisApi {

    private fun isChoiceByType(reference: KtNameReferenceExpression, target: KtTypeReference): Boolean {
        return analyze(reference) {
            val parameter = reference.mainReference.resolveToSymbol()?.psi as? KtParameter ?: return@analyze false
            val function = parameter.ownerFunction as? KtNamedFunction ?: return@analyze false
            if (function.hasModifier(KtTokens.OVERRIDE_KEYWORD)) return@analyze false
            val parameterType = parameter.symbol.returnType
            val isThrowable = isClassOrSubclassOf(parameterType, StandardClassIds.Throwable)
            val isSealed = (parameterType.symbol as? KaClassSymbol)?.modality == KaSymbolModality.SEALED
            val isWidening = parameterType.withNullability(false).isSubtypeOf(target.type.withNullability(false))
            !(isThrowable || isSealed || isWidening)
        }
    }

    private fun check(operand: KtExpression?, target: KtTypeReference?, entity: KtElement, operator: String) {
        val reference = KtPsiUtil.deparenthesize(operand) as? KtNameReferenceExpression ?: return
        if (target == null || !isChoiceByType(reference, target)) return
        val message = "Ask for '${target.text}' in the signature instead of checking the parameter " +
            "'${reference.text}' with '$operator': a failed check silently changes the behaviour instead of " +
            "failing to compile (function-body.kt.md, A function asks for the exact type)."
        report(Finding(Entity.from(entity), message))
    }

    override fun visitIsExpression(expression: KtIsExpression) {
        super.visitIsExpression(expression)
        check(expression.leftHandSide, expression.typeReference, expression, expression.operationReference.text)
    }

    override fun visitWhenConditionIsPattern(condition: KtWhenConditionIsPattern) {
        super.visitWhenConditionIsPattern(condition)
        val subject = condition.getStrictParentOfType<KtWhenExpression>()?.subjectExpression
        check(subject, condition.typeReference, condition, if (condition.isNegated) NOT_IS else IS)
    }

    override fun visitBinaryWithTypeRHSExpression(expression: KtBinaryExpressionWithTypeRHS) {
        super.visitBinaryWithTypeRHSExpression(expression)
        check(expression.left, expression.right, expression, expression.operationReference.text)
    }

    override fun visitQualifiedExpression(expression: KtQualifiedExpression) {
        super.visitQualifiedExpression(expression)
        val call = expression.selectorExpression as? KtCallExpression ?: return
        if (call.calleeExpression?.text != TRY_CAST) return
        check(expression.receiverExpression, call.typeArguments.singleOrNull()?.typeReference, expression, TRY_CAST)
    }

    private companion object {
        const val IS = "is"
        const val NOT_IS = "!is"
        const val TRY_CAST = "tryCast"
        const val DESCRIPTION = "A function asks for the exact type in its signature, never casts a parameter."
    }
}

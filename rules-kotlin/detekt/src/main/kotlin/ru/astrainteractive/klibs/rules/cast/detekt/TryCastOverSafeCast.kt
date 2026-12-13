package ru.astrainteractive.klibs.rules.cast.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBinaryExpressionWithTypeRHS
import org.jetbrains.kotlin.psi.KtTypeParameter
import org.jetbrains.kotlin.psi.KtTypeParameterListOwner
import org.jetbrains.kotlin.psi.psiUtil.parents
import dev.detekt.api.config as ruleConfig

/**
 * Reports a safe cast `value as? T` in a project that has mikro-core: the cast is `value.tryCast<T>()`, or
 * `value?.tryCast<T>()` on a nullable value, so that the chain reads left to right without parentheses. The
 * `mikroCore` setting, on when mikro-core is in the project's version catalog, decides whether the rule speaks; a
 * project without mikro keeps `as?`. A cast to a type that mentions a type parameter that is not `reified` is
 * not reported: `tryCast` is `inline` and needs a reified type.
 */
internal class TryCastOverSafeCast(config: Config) : Rule(config, DESCRIPTION) {
    private val mikroCore: Boolean by ruleConfig(false)

    override fun visitBinaryWithTypeRHSExpression(expression: KtBinaryExpressionWithTypeRHS) {
        super.visitBinaryWithTypeRHSExpression(expression)
        if (!mikroCore) return
        if (expression.operationReference.getReferencedNameElementType() != KtTokens.AS_SAFE) return
        val typeText = expression.right?.text.orEmpty()
        val words = IDENTIFIER.findAll(typeText).map(MatchResult::value).toSet()
        val plainTypeParameters = expression.parents
            .filterIsInstance<KtTypeParameterListOwner>()
            .flatMap { owner -> owner.typeParameters }
            .filterNot { parameter -> parameter.hasModifier(KtTokens.REIFIED_KEYWORD) }
            .map(KtTypeParameter::getName)
        if (plainTypeParameters.any { name -> name in words }) return
        val message = "Replace '${expression.left.text} as? $typeText' with " +
            "${expression.left.text}.tryCast<$typeText>() (?.tryCast<$typeText>() on a nullable value): mikro-core " +
            "is in the version catalog, and tryCast reads left to right without parentheses."
        report(Finding(Entity.from(expression), message))
    }

    private companion object {
        @JvmField
        val IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_]*")
        const val DESCRIPTION = "A safe cast is value.tryCast<T>() where mikro-core is available."
    }
}

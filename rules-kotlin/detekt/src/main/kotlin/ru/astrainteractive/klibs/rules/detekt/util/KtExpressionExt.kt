package ru.astrainteractive.klibs.rules.detekt.util

import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtConstantExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtPrefixExpression
import org.jetbrains.kotlin.psi.KtStringTemplateExpression

internal fun KtExpression?.isLiteral(): Boolean {
    return when (this) {
        is KtConstantExpression -> true
        is KtStringTemplateExpression -> !hasInterpolation()
        is KtPrefixExpression -> operationToken == KtTokens.MINUS && baseExpression is KtConstantExpression
        else -> false
    }
}

internal fun KtExpression?.isConstantValue(): Boolean {
    if (this !is KtDotQualifiedExpression) return isLiteral()
    val selector = selectorExpression
    val isSingleSuffix = selector is KtNameReferenceExpression || selector is KtCallExpression
    return isSingleSuffix && receiverExpression.isLiteral()
}

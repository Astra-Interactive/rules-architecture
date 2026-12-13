package ru.astrainteractive.klibs.rules.detekt.util

import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtIfExpression
import org.jetbrains.kotlin.psi.KtThrowExpression

private const val MIN_GUARDED_STATEMENTS = 2

/**
 * Whether the `then` branch only throws, written bare or as a block of one statement: `if (error is X) throw error`.
 */
internal fun KtIfExpression.hasThrowBranch(): Boolean {
    val branch = then
    val statement = (branch as? KtBlockExpression)?.statements?.singleOrNull() ?: branch
    return statement is KtThrowExpression
}

/**
 * The `if` that is the only statement of this block, when it has no `else` and its braces hold two or more
 * statements: the shape of a guard written as a wrapping `if`. `null` for any other body.
 */
internal fun KtBlockExpression.findWrappingIf(): KtIfExpression? {
    val statement = statements.singleOrNull() as? KtIfExpression ?: return null
    if (statement.`else` != null) return null
    val statementCount = (statement.then as? KtBlockExpression)?.statements?.size ?: 1
    return statement.takeIf { statementCount >= MIN_GUARDED_STATEMENTS }
}

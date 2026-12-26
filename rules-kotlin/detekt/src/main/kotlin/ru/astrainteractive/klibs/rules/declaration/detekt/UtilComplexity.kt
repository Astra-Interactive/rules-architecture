package ru.astrainteractive.klibs.rules.declaration.detekt

import com.intellij.psi.PsiComment
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtIfExpression
import org.jetbrains.kotlin.psi.KtLoopExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtTryExpression
import org.jetbrains.kotlin.psi.KtWhenEntry
import org.jetbrains.kotlin.psi.KtWhenExpression
import org.jetbrains.kotlin.psi.psiUtil.anyDescendantOfType
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import ru.astrainteractive.klibs.rules.detekt.util.isTestSource

internal class UtilComplexity(config: Config) : Rule(config, DESCRIPTION) {
    private fun isControlFlow(expression: KtExpression): Boolean {
        return expression is KtIfExpression ||
            expression is KtWhenExpression ||
            expression is KtLoopExpression ||
            expression is KtTryExpression
    }

    private fun isNonTrivialArm(entry: KtWhenEntry): Boolean {
        val expression = entry.expression ?: return false
        if (expression is KtBlockExpression && expression.statements.size > 1) return true
        return isControlFlow(expression) || expression.anyDescendantOfType<KtExpression>(::isControlFlow)
    }

    private fun countNonBlankCodeLines(body: KtExpression): Int {
        val chars = body.text.toCharArray()
        val baseOffset = body.textRange.startOffset
        body.collectDescendantsOfType<PsiComment>().forEach { comment ->
            val start = comment.textRange.startOffset - baseOffset
            val end = comment.textRange.endOffset - baseOffset
            for (index in start until end) {
                if (chars[index] != '\n') chars[index] = ' '
            }
        }
        val stripped = String(chars)
        val inner = if (body is KtBlockExpression) {
            stripped.removePrefix("{").removeSuffix("}")
        } else {
            stripped
        }
        return inner.lineSequence().count(String::isNotBlank)
    }

    private fun isBranchNode(expression: KtExpression): Boolean {
        if (expression is KtIfExpression || expression is KtLoopExpression) return true
        val binary = expression as? KtBinaryExpression ?: return false
        return binary.operationToken == KtTokens.ANDAND || binary.operationToken == KtTokens.OROR
    }

    private fun isComplexBody(body: KtExpression): Boolean {
        if (countNonBlankCodeLines(body) > MAX_BODY_LINES) return true
        val expressions = listOf(body) + body.collectDescendantsOfType<KtExpression>()
        val hasComplexWhen = expressions
            .filterIsInstance<KtWhenExpression>()
            .any { whenExpression -> whenExpression.entries.count(::isNonTrivialArm) >= MAX_NON_TRIVIAL_WHEN_ARMS }
        if (hasComplexWhen) return true
        val branchCount = expressions.count(::isBranchNode) +
            body.collectDescendantsOfType<KtWhenEntry>().count(::isNonTrivialArm)
        return branchCount > MAX_BRANCHES
    }

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        if (function.isLocal) return
        val file = function.containingKtFile
        if (file.isTestSource()) return
        val segments = file.packageFqName.pathSegments().map(Name::asString)
        if (segments.lastOrNull() != UTIL_SEGMENT) return
        val body = function.bodyExpression ?: return
        val name = function.name ?: return
        if (!isComplexBody(body)) return
        val message = "Move '$name' out of util: complex or branching logic (>35 lines or >6 branches) " +
            "belongs in a role class (policy/, strategy/, pipeline/, codec/) rather than util/ " +
            "(patterns.md, arch-domain.md)."
        report(Finding(Entity.atName(function), message))
    }

    private companion object {
        const val UTIL_SEGMENT = "util"
        const val MAX_BODY_LINES = 35
        const val MAX_NON_TRIVIAL_WHEN_ARMS = 4
        const val MAX_BRANCHES = 6
        const val DESCRIPTION = "Complex or branching logic belongs in a role class rather than util."
    }
}

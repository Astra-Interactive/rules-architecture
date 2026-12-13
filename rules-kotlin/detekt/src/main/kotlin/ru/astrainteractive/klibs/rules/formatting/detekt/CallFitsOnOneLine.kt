package ru.astrainteractive.klibs.rules.formatting.detekt

import com.intellij.psi.PsiComment
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtSuperTypeCallEntry
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.psi.KtValueArgumentList
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import ru.astrainteractive.klibs.rules.detekt.util.joinedLineLength
import ru.astrainteractive.klibs.rules.detekt.util.maxLineLength

/**
 * Reports a call or a constructor call with one or two arguments (a trailing lambda counts as one) whose argument
 * list wraps although the call written on one line fits the project's detekt `MaxLineLength` (120 when none is
 * set): the line is measured whole, with its indentation, what precedes the parenthesis and what follows the closing
 * one. Calls with three or more arguments are `ArgumentPerLine`'s. A call is left alone when an argument spans lines
 * or a comment sits in the argument list, since those cannot be joined.
 */
internal class CallFitsOnOneLine(config: Config) : Rule(config, DESCRIPTION) {
    private val maxLineLength = config.maxLineLength()

    private fun check(
        call: KtElement,
        name: String?,
        argumentList: KtValueArgumentList?,
        trailingLambdaCount: Int
    ) {
        val list = argumentList ?: return
        val arguments = list.arguments
        val argumentCount = arguments.size.plus(trailingLambdaCount)
        if (argumentCount !in MIN_ARGUMENTS..MAX_ARGUMENTS) return
        if ('\n' !in list.text) return
        if (arguments.any { argument -> '\n' in argument.text }) return
        if (list.collectDescendantsOfType<PsiComment>().isNotEmpty()) return
        val joined = arguments.joinToString(
            separator = ", ",
            prefix = "(",
            postfix = ")",
            transform = KtValueArgument::getText
        )
        val range = list.textRange
        val length = list.containingFile.text.joinedLineLength(
            start = range.startOffset,
            end = range.endOffset,
            joinedLength = joined.length
        )
        if (length > maxLineLength) return
        val message = "'$name' takes $argumentCount argument(s) and the call fits within MaxLineLength on one " +
            "line: write the call on one line."
        report(Finding(Entity.from(call), message))
    }

    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        check(
            expression,
            expression.calleeExpression?.text,
            expression.valueArgumentList,
            expression.lambdaArguments.size
        )
    }

    override fun visitSuperTypeCallEntry(call: KtSuperTypeCallEntry) {
        super.visitSuperTypeCallEntry(call)
        check(
            call,
            call.calleeExpression.text,
            call.valueArgumentList,
            0
        )
    }

    private companion object {
        const val MIN_ARGUMENTS = 1
        const val MAX_ARGUMENTS = 2
        const val DESCRIPTION = "A call with one or two arguments that fits MaxLineLength stays on one line."
    }
}

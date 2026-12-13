package ru.astrainteractive.klibs.rules.formatting.detekt

import com.intellij.psi.PsiComment
import com.intellij.psi.PsiElement
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtClassBody
import org.jetbrains.kotlin.psi.KtFunctionLiteral
import org.jetbrains.kotlin.psi.KtObjectLiteralExpression
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.KtTryExpression
import org.jetbrains.kotlin.psi.KtWhenExpression
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import ru.astrainteractive.klibs.rules.detekt.util.joinWrappedLines
import ru.astrainteractive.klibs.rules.detekt.util.joinedLineLength
import ru.astrainteractive.klibs.rules.detekt.util.maxLineLength

/**
 * Reports a property whose initializer starts on the line of its `=` but wraps further on, although the whole
 * declaration written on one line fits the project's detekt `MaxLineLength` (120 when none is set): a chain split
 * one call per line, wrapped arguments, a lambda with one statement. A break right after the `=` is
 * `PropertyInitializerOnDeclarationLine`'s, a multi-line expression body `ExpressionBodyOnOneLine`'s. An initializer
 * that cannot be joined is left alone: a comment, a multi-line string, a `when`, a `try`, an object literal, a block
 * or a lambda with several statements, a call with three or more arguments (`ArgumentPerLine` wraps it).
 */
internal class PropertyDeclarationOnOneLine(config: Config) : Rule(config, DESCRIPTION) {
    private val maxLineLength = config.maxLineLength()

    private fun hasStructure(element: PsiElement): Boolean {
        return when (element) {
            is PsiComment, is KtWhenExpression, is KtTryExpression, is KtObjectLiteralExpression, is KtClassBody -> true
            is KtStringTemplateExpression -> '\n' in element.text
            is KtBlockExpression -> element.parent !is KtFunctionLiteral || element.statements.size > 1
            is KtCallExpression -> {
                val written = element.valueArgumentList?.arguments.orEmpty().size
                written.plus(element.lambdaArguments.size) >= MIN_WRAPPED_ARGUMENTS
            }
            else -> false
        }
    }

    override fun visitProperty(property: KtProperty) {
        super.visitProperty(property)
        val initializer = property.initializer ?: return
        if ('\n' !in initializer.text) return
        val fileText = property.containingFile.text
        val initializerRange = initializer.textRange
        val head = fileText.substring(property.valOrVarKeyword.textRange.startOffset, initializerRange.startOffset)
        val elements = listOf<PsiElement>(initializer).plus(initializer.collectDescendantsOfType<PsiElement>())
        if ('\n' in head || elements.any(::hasStructure)) return
        val length = fileText.joinedLineLength(
            start = initializerRange.startOffset,
            end = initializerRange.endOffset,
            joinedLength = initializer.text.joinWrappedLines().length
        )
        if (length > maxLineLength) return
        val message = "'${property.name}' is wrapped inside its initializer but fits within MaxLineLength on one " +
            "line: write the declaration on one line."
        report(Finding(Entity.atName(property), message))
    }

    private companion object {
        const val MIN_WRAPPED_ARGUMENTS = 3
        const val DESCRIPTION = "A property declaration that fits MaxLineLength is one line."
    }
}

package ru.astrainteractive.klibs.rules.declaration.detekt

import com.intellij.psi.PsiElement
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtModifierKeywordToken
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression
import org.jetbrains.kotlin.psi.KtClassBody
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtIfExpression
import org.jetbrains.kotlin.psi.KtLoopExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtReturnExpression
import org.jetbrains.kotlin.psi.KtTryExpression
import org.jetbrains.kotlin.psi.KtWhenExpression
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.psi.psiUtil.getStrictParentOfType
import org.jetbrains.kotlin.psi.psiUtil.parents
import ru.astrainteractive.klibs.rules.detekt.util.isTestSource
import ru.astrainteractive.klibs.rules.detekt.util.projectIntSetting

/**
 * Reports a private function that the file calls from exactly one place, other than itself: its body is written
 * inline at the call. The function stays where the document extracts it, which is silent here: a `@Composable` or
 * any annotated function, an `override`, `operator`, `infix`, `inline`, `tailrec`, extension or generic function, a
 * file in a `util` package, a function whose name another function of the file shares, one used as `::name`, one
 * with an early `return` (only a `return` that ends the body can be inlined), one called outside a function body, and
 * one whose caller and body together would exceed the project's detekt `LongMethod` limit (60 lines when none is
 * set) or whose nesting at the call and in the body together would exceed `NestedBlockDepth` (4). Both limits are
 * approximated from the lines and the nested `if`, loop, `when` and `try` expressions. Test sources are not judged.
 */
internal class SingleUsePrivateFunction(config: Config) : Rule(config, DESCRIPTION) {
    private val longMethodLines = config.projectIntSetting(
        group = "complexity",
        rule = "LongMethod",
        key = "allowedLines",
        default = DEFAULT_LINES
    )
    private val nestedDepth = config.projectIntSetting(
        group = "complexity",
        rule = "NestedBlockDepth",
        key = "allowedDepth",
        default = DEFAULT_DEPTH
    )

    private fun isControl(element: PsiElement): Boolean = CONTROL_TYPES.any { type -> type.isInstance(element) }

    private fun depth(element: PsiElement, bound: PsiElement): Int {
        return element.parents.takeWhile { scope -> scope != bound }.count(::isControl)
    }

    private fun lineCount(element: PsiElement): Int = element.text.count { char -> char == '\n' }.plus(1)

    override fun visitKtFile(file: KtFile) {
        super.visitKtFile(file)
        val isUtil = file.packageFqName.pathSegments().map(Name::asString).contains(UTIL)
        if (isUtil || file.isTestSource()) return
        val functions = file.collectDescendantsOfType<KtNamedFunction>()
        val nameCounts = functions.mapNotNull(KtNamedFunction::getName).groupingBy { name -> name }.eachCount()
        val references = file.collectDescendantsOfType<KtCallableReferenceExpression>()
            .map { reference -> reference.callableReference.getReferencedName() }
            .toSet()
        val calls = file.collectDescendantsOfType<KtCallExpression>().groupBy { call ->
            (call.calleeExpression as? KtNameReferenceExpression)?.getReferencedName()
        }
        for (function in functions) {
            if (!function.hasModifier(KtTokens.PRIVATE_KEYWORD) || !function.hasBody()) continue
            if (function.parent !is KtFile && function.parent !is KtClassBody) continue
            if (function.annotationEntries.isNotEmpty() || INLINE_BLOCKERS.any(function::hasModifier)) continue
            if (function.receiverTypeReference != null || function.typeParameters.isNotEmpty()) continue
            if (nameCounts[function.name] != 1 || function.name in references) continue
            val site = calls[function.name].orEmpty().singleOrNull() ?: continue
            val caller = site.getStrictParentOfType<KtNamedFunction>() ?: continue
            if (function.textRange.contains(site.textRange)) continue
            if (site.parents.takeWhile { scope -> scope != caller }.any { scope -> scope is KtClassOrObject }) continue
            val returns = function.collectDescendantsOfType<KtReturnExpression>()
            val last = function.bodyBlockExpression?.statements?.lastOrNull()
            if (returns.isNotEmpty() && (returns.size > 1 || returns.single() != last)) continue
            if (lineCount(caller).plus(lineCount(function)) > longMethodLines) continue
            val calleeDepth = function.collectDescendantsOfType<KtExpression> { element -> isControl(element) }
                .maxOfOrNull { element -> depth(element, function).plus(1) }
                ?: 0
            if (depth(site, caller).plus(calleeDepth) > nestedDepth) continue
            val message = "The private function '${function.name}' is called only from '${caller.name}': write " +
                "its body inline at the call; a function stays only where a rule extracts it (a body over " +
                "LongMethod or NestedBlockDepth, a @Composable, a pure transition in util)."
            report(Finding(Entity.atName(function), message))
        }
    }

    private companion object {
        const val UTIL = "util"
        const val DEFAULT_LINES = 60
        const val DEFAULT_DEPTH = 4
        const val DESCRIPTION = "A private function called from one place is written inline there."

        @JvmField
        val CONTROL_TYPES: List<Class<*>> = listOf(
            KtIfExpression::class.java,
            KtLoopExpression::class.java,
            KtWhenExpression::class.java,
            KtTryExpression::class.java
        )

        @JvmField
        val INLINE_BLOCKERS: List<KtModifierKeywordToken> = listOf(
            KtTokens.OVERRIDE_KEYWORD,
            KtTokens.OPERATOR_KEYWORD,
            KtTokens.INFIX_KEYWORD,
            KtTokens.INLINE_KEYWORD,
            KtTokens.TAILREC_KEYWORD,
            KtTokens.EXTERNAL_KEYWORD,
            KtTokens.EXPECT_KEYWORD,
            KtTokens.ACTUAL_KEYWORD
        )
    }
}

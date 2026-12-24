package ru.astrainteractive.klibs.rules.ordering.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.psi.hasAnnotation
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtInitializerList
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import ru.astrainteractive.klibs.rules.detekt.util.isConstantValue
import ru.astrainteractive.klibs.rules.detekt.util.isLiteral

internal class TopLevelConstant(config: Config) : Rule(config, DESCRIPTION) {

    private fun hasOnlyLiteralArguments(initializer: KtExpression?): Boolean {
        val selector = (initializer as? KtDotQualifiedExpression)?.selectorExpression
        val call = selector as? KtCallExpression ?: return true
        return call.valueArguments.all { argument -> argument.getArgumentExpression().isLiteral() }
    }

    private fun isConstant(property: KtProperty): Boolean {
        if (property.hasModifier(KtTokens.EXPECT_KEYWORD) || property.hasModifier(KtTokens.ACTUAL_KEYWORD)) return false
        if (property.hasModifier(KtTokens.CONST_KEYWORD)) return true
        if (property.isVar) return false
        val initializer = property.initializer
        return initializer.isConstantValue() && hasOnlyLiteralArguments(initializer)
    }

    override fun visitKtFile(file: KtFile) {
        super.visitKtFile(file)
        val types = file.declarations.filterIsInstance<KtClassOrObject>()
        val isComposableFile = file.declarations.filterIsInstance<KtNamedFunction>()
            .any { function -> function.hasAnnotation(COMPOSABLE) }
        if (isComposableFile) return
        val hasClass = types.any { type -> type is KtClass }
        val advice = when {
            types.isEmpty() -> TYPELESS_FILE_ADVICE
            hasClass -> COMPANION_ADVICE
            else -> "into the object '${types.first().name}': a file that declares a type holds no top-level constant."
        }
        val argumentsReadBeforeTarget: List<KtElement> = if (hasClass) {
            file.collectDescendantsOfType<KtInitializerList>()
        } else {
            types.mapNotNull(KtClassOrObject::getSuperTypeList)
        }
        val namesReadBeforeTarget = argumentsReadBeforeTarget
            .flatMap { arguments -> arguments.collectDescendantsOfType<KtNameReferenceExpression>() }
            .map(KtNameReferenceExpression::getReferencedName)
            .toSet()
        file.declarations.filterIsInstance<KtProperty>()
            .filter(::isConstant)
            .filterNot { property -> property.name in namesReadBeforeTarget }
            .forEach { property ->
                report(Finding(Entity.atName(property), "Move the constant '${property.name}' $advice"))
            }
    }

    private companion object {
        const val COMPOSABLE = "Composable"
        const val COMPANION_ADVICE = "to the companion object of the type that uses it: a file that declares a type " +
            "holds no top-level constant."
        const val DESCRIPTION = "A constant lives in the type that uses it, never at the top level of a file."
        const val TYPELESS_FILE_ADVICE = "to the companion object of the type that uses it or that it describes, or " +
            "make it a local val of the one function that uses it: a file holds no top-level constant."
    }
}

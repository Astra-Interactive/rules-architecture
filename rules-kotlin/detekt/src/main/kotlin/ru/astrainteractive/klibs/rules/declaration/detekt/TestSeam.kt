package ru.astrainteractive.klibs.rules.declaration.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtAnnotationEntry
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtConstructor
import org.jetbrains.kotlin.psi.KtFunctionType
import org.jetbrains.kotlin.psi.KtNullableType
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.psiUtil.parents
import ru.astrainteractive.klibs.rules.detekt.util.isTestSource
import ru.astrainteractive.klibs.rules.detekt.util.unitContextOrNull

internal class TestSeam(config: Config) : Rule(config, DESCRIPTION) {
    private val isPublishedLibrary: Boolean by lazy { config.unitContextOrNull()?.publishedLibrary == true }

    override fun visitParameter(parameter: KtParameter) {
        super.visitParameter(parameter)
        if (isPublishedLibrary) return
        if (parameter.ownerFunction !is KtConstructor<*>) return
        val typeElement = parameter.typeReference?.typeElement
        val type = (typeElement as? KtNullableType)?.innerType ?: typeElement
        if (type !is KtFunctionType) return
        val isSlot = parameter.typeReference?.text.orEmpty().contains(COMPOSABLE)
        if (isSlot || CallbackDeclaration.CALLBACK_NAME.matches(parameter.name.orEmpty())) return
        val isExternal = parameter.parents.filterIsInstance<KtClassOrObject>()
            .any { owner -> owner.hasModifier(KtTokens.EXTERNAL_KEYWORD) }
        if (isExternal || parameter.containingKtFile.isTestSource()) return
        val message = "The constructor parameter '${parameter.name}' is a function type: inject the behaviour it " +
            "stands for as a dependency (a clock, a client, a repository), not as a lambda that exists so a test " +
            "can replace it."
        report(Finding(Entity.atName(parameter), message))
    }

    override fun visitAnnotationEntry(annotationEntry: KtAnnotationEntry) {
        super.visitAnnotationEntry(annotationEntry)
        if (annotationEntry.shortName?.asString() != VISIBLE_FOR_TESTING) return
        if (annotationEntry.containingKtFile.isTestSource()) return
        val message = "@VisibleForTesting widens a member only so a test can reach it: keep it private and check " +
            "the behaviour through the public API, or on the platform that runs the path."
        report(Finding(Entity.from(annotationEntry), message))
    }

    private companion object {
        const val COMPOSABLE = "@Composable"
        const val VISIBLE_FOR_TESTING = "VisibleForTesting"
        const val DESCRIPTION = "No test seams: no function-typed constructor parameter and no @VisibleForTesting."
    }
}

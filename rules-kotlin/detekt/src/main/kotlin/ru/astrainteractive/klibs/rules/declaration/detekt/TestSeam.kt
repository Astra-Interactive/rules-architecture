package ru.astrainteractive.klibs.rules.declaration.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.psi.KtAnnotationEntry
import org.jetbrains.kotlin.psi.KtConstructor
import org.jetbrains.kotlin.psi.KtFunctionType
import org.jetbrains.kotlin.psi.KtNullableType
import org.jetbrains.kotlin.psi.KtParameter
import ru.astrainteractive.klibs.rules.detekt.util.isTestSource

/**
 * Reports a test seam: a function-typed constructor parameter (a lambda, a `suspend` lambda, a nullable one, one
 * with a receiver) and a `@VisibleForTesting` annotation. A dependency is injected for the behaviour it provides,
 * never as a lambda or a wider member that exists only so a test can replace or reach something. A `@Composable`
 * slot, an `on…` parameter (judged by `CallbackDeclaration`) and the test sources are not judged; a `typealias` of
 * a function type is not resolved.
 */
internal class TestSeam(config: Config) : Rule(config, DESCRIPTION) {

    override fun visitParameter(parameter: KtParameter) {
        super.visitParameter(parameter)
        if (parameter.ownerFunction !is KtConstructor<*>) return
        val typeElement = parameter.typeReference?.typeElement
        val type = (typeElement as? KtNullableType)?.innerType ?: typeElement
        if (type !is KtFunctionType) return
        val isSlot = parameter.typeReference?.text.orEmpty().contains(COMPOSABLE)
        if (isSlot || CallbackDeclaration.CALLBACK_NAME.matches(parameter.name.orEmpty())) return
        if (parameter.containingKtFile.isTestSource()) return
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

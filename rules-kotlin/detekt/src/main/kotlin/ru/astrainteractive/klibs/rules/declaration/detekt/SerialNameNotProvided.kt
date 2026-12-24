package ru.astrainteractive.klibs.rules.declaration.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.psi.hasAnnotation
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtPropertyAccessor
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtValueArgumentName
import org.jetbrains.kotlin.psi.psiUtil.anyDescendantOfType

/**
 * Reports a serialized property of a `@Serializable` class that carries no `@SerialName`.
 * Only a property with a backing field is serialized, so a computed, an abstract and a delegated property are exempt,
 * and so is a `@Transient` one; an enum entry cannot carry the annotation.
 */
internal class SerialNameNotProvided(config: Config) : Rule(config, DESCRIPTION) {

    private fun isBackingField(reference: KtNameReferenceExpression): Boolean {
        if (reference.getReferencedName() != BACKING_FIELD) return false
        return when (val parent = reference.parent) {
            is KtQualifiedExpression -> parent.receiverExpression == reference
            is KtCallExpression, is KtValueArgumentName -> false
            else -> true
        }
    }

    private fun readsBackingField(accessor: KtPropertyAccessor): Boolean {
        return accessor.anyDescendantOfType<KtNameReferenceExpression>(::isBackingField)
    }

    private fun hasBackingField(property: KtProperty): Boolean {
        if (property.hasDelegate() || property.hasModifier(KtTokens.ABSTRACT_KEYWORD)) return false
        if (property.hasInitializer() || property.fieldDeclaration != null) return true
        if (property.getter?.hasBody() != true) return true
        return property.accessors.any(::readsBackingField)
    }

    override fun visitClass(klass: KtClass) {
        super.visitClass(klass)
        if (klass.isInterface() || !klass.hasAnnotation(SERIALIZABLE)) return
        klass.primaryConstructorParameters
            .filter(KtParameter::hasValOrVar)
            .forEach(::reportMissingSerialName)
        klass.getBody()
            ?.properties
            .orEmpty()
            .filter(::hasBackingField)
            .forEach(::reportMissingSerialName)
    }

    private fun reportMissingSerialName(property: KtNamedDeclaration) {
        if (property.hasAnnotation(TRANSIENT)) return
        if (property.hasAnnotation(SERIAL_NAME)) return
        val message = "Annotate '${property.name}' with @SerialName."
        report(Finding(Entity.from(property), message))
    }

    private companion object {
        const val DESCRIPTION = "A serialized property of a @Serializable class carries @SerialName."
        const val SERIALIZABLE = "Serializable"
        const val SERIAL_NAME = "SerialName"
        const val TRANSIENT = "Transient"
        const val BACKING_FIELD = "field"
    }
}

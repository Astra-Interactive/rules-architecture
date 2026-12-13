package ru.astrainteractive.klibs.rules.declaration.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.psi.hasAnnotation
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtNullableType
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtUserType
import org.jetbrains.kotlin.psi.psiUtil.getStrictParentOfType
import ru.astrainteractive.klibs.rules.detekt.util.isDomainModelPackage
import ru.astrainteractive.klibs.rules.detekt.util.isTechnologySegment
import ru.astrainteractive.klibs.rules.detekt.util.projectTechnologyWords
import dev.detekt.api.config as ruleConfig

/**
 * Reports a bare identifier: a property or constructor property named `id` or `…Id` typed as a string, a number
 * or a UUID, and a class named `…Id` that is not a value class. A `@Serializable` class outside a domain `model`
 * package, a technology package (`exposed`, `room`, `table`, `entity`, `contract`, …) and an `override` keep the
 * primitive, because there the format or the supertype dictates it. A serializable entity in a domain `model`
 * package still carries a typed identifier (`domain-shape.kt.md`, Identifiers).
 */
internal class BareIdentifier(config: Config) : Rule(config, DESCRIPTION) {
    private val technologyWords: List<String> by ruleConfig(emptyList())
    private val allTechnologyWords: List<String> by lazy { config.projectTechnologyWords(technologyWords) }

    private fun primitiveTypeName(declaration: KtCallableDeclaration): String? {
        val typeElement = declaration.typeReference?.typeElement
        val userType = when (typeElement) {
            is KtNullableType -> typeElement.innerType as? KtUserType
            is KtUserType -> typeElement
            else -> null
        }
        return userType?.referencedName?.takeIf { name -> name in PRIMITIVE_TYPES }
    }

    private fun packageSegments(declaration: KtCallableDeclaration): List<String> {
        return declaration.containingKtFile.packageFqName.pathSegments().map(Name::asString)
    }

    private fun isTechnologyPackage(declaration: KtCallableDeclaration): Boolean {
        return packageSegments(declaration).any { segment ->
            isTechnologySegment(segment, allTechnologyWords) || segment == CONTRACT_SEGMENT
        }
    }

    private fun isExempt(declaration: KtCallableDeclaration, owner: KtClassOrObject): Boolean {
        if (declaration.hasModifier(KtTokens.OVERRIDE_KEYWORD)) return true
        val isDomainModel = isDomainModelPackage(packageSegments(declaration), allTechnologyWords)
        if (owner.hasAnnotation(SERIALIZABLE) && !isDomainModel) return true
        return isTechnologyPackage(declaration)
    }

    private fun check(declaration: KtCallableDeclaration) {
        val name = declaration.name ?: return
        if (!IDENTIFIER_NAME.matches(name)) return
        val typeName = primitiveTypeName(declaration) ?: return
        val owner = declaration.getStrictParentOfType<KtClassOrObject>() ?: return
        if (isExempt(declaration, owner)) return
        val message = "'$name' is an identifier typed $typeName: give it a typed identifier, a value class such " +
            "as PlayerId, instead of the bare primitive."
        report(Finding(Entity.from(declaration), message))
    }

    override fun visitProperty(property: KtProperty) {
        super.visitProperty(property)
        if (!property.isLocal) check(property)
    }

    override fun visitParameter(parameter: KtParameter) {
        super.visitParameter(parameter)
        if (parameter.hasValOrVar()) check(parameter)
    }

    override fun visitClass(klass: KtClass) {
        super.visitClass(klass)
        val name = klass.name ?: return
        if (!name.endsWith(ID_SUFFIX) || klass.isInterface() || klass.isEnum()) return
        if (klass.isValue() || klass.isInline()) return
        val message = "'$name' is an identifier: make it a @JvmInline value class over the primitive."
        report(Finding(Entity.atName(klass), message))
    }

    private companion object {
        const val SERIALIZABLE = "Serializable"
        const val ID_SUFFIX = "Id"
        const val CONTRACT_SEGMENT = "contract"

        @JvmField
        val IDENTIFIER_NAME = Regex("id|.*[a-z0-9]Id")

        @JvmField
        val PRIMITIVE_TYPES = setOf(
            "String",
            "Int",
            "Long",
            "UUID",
            "Uuid"
        )

        const val DESCRIPTION = "An entity carries a typed identifier, a value class, never a bare string or number."
    }
}

package ru.astrainteractive.klibs.rules.naming.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import dev.detekt.psi.hasAnnotation
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtObjectDeclaration
import org.jetbrains.kotlin.psi.psiUtil.containingClassOrObject
import ru.astrainteractive.klibs.rules.detekt.util.isClassOrSubclassOf
import ru.astrainteractive.klibs.rules.detekt.util.isTestSource

/**
 * Reports a function whose first camel-case word is a verb of the verb table that fixes the return type and whose
 * resolved return type does not match: `create…` and `parse…` return `Result`, `find…` returns a nullable type (a
 * collection, a sequence, a map or an array is allowed), `is…`, `has…`, `can…` and `should…` return `Boolean`,
 * `format…` returns text (`String`, or another `CharSequence`). The return type is the declared one or, for an
 * expression body, the inferred one; a function whose type cannot be known (an unresolved type, a type parameter, a
 * platform type) is not reported. Overrides, `@Composable` and `@Test` functions, test sources and a `create…`
 * function of a companion object, which `CompanionFactoryFunction` reports, are skipped.
 */
internal class VerbReturnType(config: Config) : Rule(config, DESCRIPTION), RequiresAnalysisApi {

    private enum class Expectation(val returns: String, val reason: String) {
        RESULT("Result", "a create or parse function returns Result"),
        NULLABLE("a nullable type", "a find function is a lookup that may return null, a collection is allowed"),
        BOOLEAN("Boolean", "an is, has, can or should function is a predicate"),
        TEXT("String", "a format function turns a value into text")
    }

    private fun isExempt(function: KtNamedFunction, verb: String): Boolean {
        if (function.containingKtFile.isTestSource()) return true
        if (function.hasModifier(KtTokens.OVERRIDE_KEYWORD)) return true
        if (EXEMPT_ANNOTATIONS.any(function::hasAnnotation)) return true
        val owner = function.containingClassOrObject as? KtObjectDeclaration
        return verb == CREATE && owner?.isCompanion() == true
    }

    private fun KaSession.isCollection(type: KaType): Boolean {
        return type.isArrayOrPrimitiveArray || COLLECTION_TYPES.any { classId -> isClassOrSubclassOf(type, classId) }
    }

    private fun KaSession.isMismatch(expectation: Expectation, type: KaType): Boolean {
        if (type !is KaClassType) return false
        val isNullable = type.isMarkedNullable
        return when (expectation) {
            Expectation.RESULT -> isNullable || !isClassOrSubclassOf(type, StandardClassIds.Result)
            Expectation.NULLABLE -> !isNullable && !isCollection(type)
            Expectation.BOOLEAN -> isNullable || !isClassOrSubclassOf(type, StandardClassIds.Boolean)
            Expectation.TEXT -> isNullable || !isClassOrSubclassOf(type, StandardClassIds.CharSequence)
        }
    }

    override fun visitNamedFunction(function: KtNamedFunction) {
        super.visitNamedFunction(function)
        val name = function.name ?: return
        val verb = name.split(WORD_START).firstOrNull(String::isNotEmpty)?.lowercase() ?: return
        val expectation = EXPECTATIONS[verb] ?: return
        if (isExempt(function, verb)) return
        if (!analyze(function) { isMismatch(expectation, function.symbol.returnType) }) return
        val message = "Return ${expectation.returns} from '$name', or take another verb from the verb table: " +
            "${expectation.reason} (function-naming.kt.md, Verb return types)."
        report(Finding(Entity.atName(function), message))
    }

    private companion object {
        const val CREATE = "create"

        @JvmField
        val WORD_START = Regex("(?=[A-Z])|_")

        @JvmField
        val EXPECTATIONS = mapOf(
            CREATE to Expectation.RESULT,
            "parse" to Expectation.RESULT,
            "find" to Expectation.NULLABLE,
            "is" to Expectation.BOOLEAN,
            "has" to Expectation.BOOLEAN,
            "can" to Expectation.BOOLEAN,
            "should" to Expectation.BOOLEAN,
            "format" to Expectation.TEXT
        )

        @JvmField
        val COLLECTION_TYPES = listOf(
            StandardClassIds.Iterable,
            StandardClassIds.Map,
            StandardClassIds.Sequence
        )

        @JvmField
        val EXEMPT_ANNOTATIONS = listOf("Composable", "Test")
        const val DESCRIPTION = "A function named create, parse, find, is, has, can, should or format returns the " +
            "type that verb stands for."
    }
}

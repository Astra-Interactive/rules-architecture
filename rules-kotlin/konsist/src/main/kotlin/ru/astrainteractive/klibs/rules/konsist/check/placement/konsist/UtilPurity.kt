package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.declaration.KoFunctionDeclaration
import com.lemonappdev.konsist.api.declaration.KoPropertyDeclaration
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.ArchitectureCheck
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.check.model.util.simpleName
import ru.astrainteractive.klibs.rules.konsist.check.model.util.withoutNonCode
import ru.astrainteractive.klibs.rules.konsist.layout.model.Kind

/**
 * Checks that `util` does no I/O and keeps no state (`arch-package.md`, Concepts and kinds 3, the `util` row): a
 * `suspend` function is reported, and so is a top-level `var` and a top-level `val` that holds mutable state
 * (`MutableStateFlow`, `MutableSharedFlow`, `MutableList`, `MutableMap`, `MutableSet`, `MutableState` and its
 * primitive and snapshot variants, their `mutable…Of` builders, `Mutex`, an atomic or accumulator class by name
 * (`AtomicInteger`, `AtomicDouble`, `AtomicRef`, `LongAdder`, `DoubleAccumulator`, …), a type of
 * `java.util.concurrent.atomic`, `kotlinx.atomicfu` or `kotlin.concurrent.Atomic…` by qualified name or explicit
 * import, and `kotlinx.atomicfu.atomic(…)`). A `val` holds state when its declared type names it (a function type never
 * does) or when the outermost call of its initializer builds it, `apply` and `also` being transparent; a
 * lambda, a delegate, a getter and an enum entry hold none. An extension property has no backing field, so it is
 * never state; a `const val` and a `val` of immutable values pass. Contracts in `util` are `UtilShape`'s.
 */
internal class UtilPurity : ArchitectureCheck {
    override val unitKinds: Set<UnitKind> = UnitKind.entries.toSet()

    private fun checkSuspendFunctions(sources: UnitSources, file: KoFileDeclaration): List<Violation> {
        return file.functions(includeNested = false, includeLocal = false)
            .filter(KoFunctionDeclaration::hasSuspendModifier)
            .map { function ->
                val receiverType = function.receiverType
                val subject = if (receiverType == null) function.name else "${receiverType.simpleName}.${function.name}"
                sources.createViolation(
                    RULE,
                    file,
                    function,
                    subject,
                    "Move ${function.name} out of util: util does no I/O: a member of its owner or a contract " +
                        "(arch-package.md, util row)."
                )
            }
    }

    private fun findDeclarationTail(property: KoPropertyDeclaration): String {
        val code = property.text.withoutNonCode()
        val head = Regex("""\b(?:val|var)\s+(?:<[^>]*>\s*)?${Regex.escape(property.name)}""").find(code) ?: return ""
        return ACCESSOR.split(code.substring(head.range.last + 1), limit = 2).first().trim()
    }

    private fun findChainSegments(expression: String): List<String> {
        val segments = mutableListOf(StringBuilder())
        var depth = 0
        var previous = ' '
        for (char in expression) {
            if (char in OPENING) depth++
            if (char in CLOSING && !(char == '>' && previous == '-')) depth = maxOf(0, depth - 1)
            if (char == '.' && depth == 0) segments.add(StringBuilder()) else segments.last().append(char)
            previous = char
        }
        return segments.map { segment -> segment.toString().trim().trimEnd('?') }
    }

    private fun findCallee(segment: String): String? = CALL.find(segment)?.groupValues?.get(1)

    private fun findImportedNames(file: KoFileDeclaration): String {
        return file.imports
            .filter { declaration ->
                val isAtomicFu = declaration.name == ATOMICFU
                if (declaration.isWildcard) isAtomicFu else ATOMIC_IMPORT.containsMatchIn(declaration.name)
            }
            .joinToString("") { declaration ->
                val visibleName = declaration.alias?.name ?: declaration.name.substringAfterLast('.')
                "|" + Regex.escape(if (declaration.isWildcard) ATOMICFU_BUILDER else visibleName)
            }
    }

    private fun isStateCall(initializer: String, classes: String): Boolean {
        val chain = findChainSegments(initializer.trim())
            .dropLastWhile { link -> findCallee(link) in SCOPE_FUNCTIONS }
        val callee = chain.lastOrNull()?.let(::findCallee) ?: return false
        val qualifier = chain.dropLast(1).joinToString(".") + "."
        return Regex("(?:$classes|$STATE_BUILDERS)").matches(callee) || ATOMIC_QUALIFIER.containsMatchIn(qualifier)
    }

    private fun holdsState(property: KoPropertyDeclaration, classes: String): Boolean {
        if (property.isVar) return true
        val tail = findDeclarationTail(property)
        if (tail.startsWith("=")) return isStateCall(tail.removePrefix("="), classes)
        if (!tail.startsWith(":")) return false
        val declared = tail.removePrefix(":")
        val type = declared.substringBefore('=')
        if (FUNCTION_ARROW in type) return false
        return Regex("""\b(?:$classes)\b|$ATOMIC_QUALIFIER_TEXT""").containsMatchIn(type) ||
            isStateCall(declared.substringAfter('=', ""), classes)
    }

    private fun checkState(sources: UnitSources, file: KoFileDeclaration): List<Violation> {
        val classes = STATE_CLASSES + findImportedNames(file)
        return file.properties(includeNested = false)
            .filterNot(KoPropertyDeclaration::isExtension)
            .filter { property -> holdsState(property, classes) }
            .map { property ->
                sources.createViolation(
                    RULE,
                    file,
                    property,
                    property.name,
                    "Move ${property.name} out of util: util keeps no state: a member of its owner or a contract " +
                        "(arch-package.md, util row)."
                )
            }
    }

    override fun check(sources: UnitSources): List<Violation> {
        return sources.mainFiles
            .filter { file -> sources.placementOf(file)?.kind == Kind.UTIL }
            .flatMap { file -> checkSuspendFunctions(sources, file) + checkState(sources, file) }
    }

    private companion object {
        const val RULE = "UtilPurity"

        const val FUNCTION_ARROW = "->"
        const val OPENING = "([{<"
        const val CLOSING = ")]}>"
        const val ATOMICFU = "kotlinx.atomicfu"
        const val ATOMICFU_BUILDER = "atomic"
        const val STATE_CLASSES = """Mutable(?:StateFlow|SharedFlow|List|Map|Set|Collection|\w*State)|Mutex|""" +
            """Atomic(?:Integer|Int|Long|Boolean|Reference|MarkableReference|StampedReference|Double|Ref|Array|""" +
            """NativePtr)(?:Array)?|LongAdder|DoubleAdder|LongAccumulator|DoubleAccumulator|""" +
            """SnapshotState(?:List|Map)"""
        const val STATE_BUILDERS = """mutable(?:List|Map|Set)Of|mutable\w*State\w*Of"""
        const val ATOMIC_QUALIFIER_TEXT = """\b(?:java\.util\.concurrent\.atomic|kotlinx\.atomicfu)\.|""" +
            """\bkotlin\.concurrent\.Atomic"""

        @JvmField
        val ATOMIC_QUALIFIER = Regex(ATOMIC_QUALIFIER_TEXT)

        @JvmField
        val ATOMIC_IMPORT = Regex(
            """^(?:java\.util\.concurrent\.atomic|kotlinx\.atomicfu)\.|^kotlin\.concurrent\.Atomic"""
        )

        @JvmField
        val SCOPE_FUNCTIONS = setOf("apply", "also")

        @JvmField
        val ACCESSOR = Regex("""(?:^|\s)(?:get|set)\s*\(""")

        @JvmField
        val CALL = Regex("""^([A-Za-z_]\w*)\s*[<({]""")
    }
}

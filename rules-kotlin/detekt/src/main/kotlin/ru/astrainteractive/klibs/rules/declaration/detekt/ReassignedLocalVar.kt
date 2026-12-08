package ru.astrainteractive.klibs.rules.declaration.detekt

import com.intellij.psi.PsiElement
import com.intellij.psi.tree.IElementType
import com.intellij.psi.util.PsiTreeUtil
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtBinaryExpression
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFunction
import org.jetbrains.kotlin.psi.KtIfExpression
import org.jetbrains.kotlin.psi.KtLoopExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtUnaryExpression
import org.jetbrains.kotlin.psi.KtWhenEntry
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.psi.psiUtil.parents

/**
 * Reports a local `var` whose every assignment (`=`, `+=`, `++`, …) sits in the body of a `for` or `while` loop or
 * in an `if` or `when` branch, instead of the result being one expression (`fold`, `sumOf`, `map`, `buildList`,
 * `joinToString`, a `val` initialized by `if` or `when`). A `var` is left alone when:
 * - it is also assigned anywhere else (straight-line code, a lambda, a function), which makes it state, not a result;
 * - a loop that assigns it also reads it, other than as the target of its own assignment: a cursor
 *   (`while (node != null) { node = node.next }`) or a value carried from one pass to the next;
 * - the same name is declared again in the scope.
 * A property, a delegated local and a `var` that is never assigned are not judged.
 */
internal class ReassignedLocalVar(config: Config) : Rule(config, DESCRIPTION) {

    private enum class Placement { LOOP, BRANCH, CARRIED, OTHER }

    private fun KtExpression?.encloses(element: PsiElement): Boolean {
        return this != null && PsiTreeUtil.isAncestor(this, element, false)
    }

    override fun visitProperty(property: KtProperty) {
        super.visitProperty(property)
        if (!property.isLocal || !property.isVar || property.hasDelegate()) return
        val name = property.name ?: return
        val scope = property.parent
        val declarations = scope.collectDescendantsOfType<KtNamedDeclaration> { declaration ->
            declaration.name == name && (declaration is KtProperty || declaration is KtParameter)
        }
        if (declarations.size > 1) return
        val writes = scope.collectDescendantsOfType<KtExpression> { candidate ->
            val target = when (candidate) {
                is KtBinaryExpression -> candidate.left.takeIf { candidate.operationToken in ASSIGNMENTS }
                is KtUnaryExpression -> candidate.baseExpression.takeIf { candidate.operationToken in INCREMENTS }
                else -> null
            }
            (target as? KtNameReferenceExpression)?.getReferencedName() == name
        }
        val placements = writes.map { write ->
            val scopes = write.parents.takeWhile { enclosing -> enclosing != scope }.toList()
            val loops = scopes.filterIsInstance<KtLoopExpression>().filter { loop -> loop.body.encloses(write) }
            val isCarried = loops.any { loop ->
                loop.collectDescendantsOfType<KtNameReferenceExpression> { reference ->
                    val parent = reference.parent
                    val operands = parent.children.filterIsInstance<KtNameReferenceExpression>()
                    val isTarget = parent in writes && operands.first() == reference
                    reference.getReferencedName() == name && !isTarget
                }.isNotEmpty()
            }
            val isBranch = scopes.any { enclosing ->
                when (enclosing) {
                    is KtIfExpression -> enclosing.then.encloses(write) || enclosing.`else`.encloses(write)
                    is KtWhenEntry -> enclosing.expression.encloses(write)
                    else -> false
                }
            }
            when {
                scopes.any { enclosing -> enclosing is KtFunction || enclosing is KtClassOrObject } -> Placement.OTHER
                isCarried -> Placement.CARRIED
                loops.isNotEmpty() -> Placement.LOOP
                isBranch -> Placement.BRANCH
                else -> Placement.OTHER
            }
        }
        if (placements.isEmpty()) return
        if (placements.any { placement -> placement != Placement.LOOP && placement != Placement.BRANCH }) return
        val where = if (Placement.LOOP in placements) "a loop" else "a branch"
        val message = "The local var '$name' is reassigned in $where: build the result as one expression " +
            "(fold, sumOf, map, buildList, joinToString, or a val initialized by an if or when expression)."
        report(Finding(Entity.atName(property), message))
    }

    private companion object {
        @JvmField
        val ASSIGNMENTS = setOf<IElementType>(
            KtTokens.EQ,
            KtTokens.PLUSEQ,
            KtTokens.MINUSEQ,
            KtTokens.MULTEQ,
            KtTokens.DIVEQ,
            KtTokens.PERCEQ
        )

        @JvmField
        val INCREMENTS = setOf<IElementType>(KtTokens.PLUSPLUS, KtTokens.MINUSMINUS)
        const val DESCRIPTION = "A local result is one expression, not a var that a loop or an if reassigns."
    }
}

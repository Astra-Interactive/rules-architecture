package ru.astrainteractive.klibs.rules.declaration.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtClassInitializer
import org.jetbrains.kotlin.psi.KtExpression
import ru.astrainteractive.klibs.rules.detekt.util.isDomainModelPackage
import ru.astrainteractive.klibs.rules.detekt.util.projectTechnologyWords
import dev.detekt.api.config as ruleConfig

/**
 * Reports a statement in an `init` block of a type in a domain `model` package that is not a `require`,
 * `requireNotNull`, `check` or `checkNotNull` call: a type with an invariant checks it in `init` and nothing
 * else, and a rule is a function in `util` (`arch-domain.kt.md`, first point). A technology package keeps its own
 * representation and is not checked.
 */
internal class ModelInitShape(config: Config) : Rule(config, DESCRIPTION) {
    private val technologyWords: List<String> by ruleConfig(emptyList())
    private val allTechnologyWords: List<String> by lazy { config.projectTechnologyWords(technologyWords) }

    private fun isInvariantCheck(statement: KtExpression): Boolean {
        val call = statement as? KtCallExpression ?: return false
        return call.calleeExpression?.text in INVARIANT_CALLS
    }

    override fun visitClassInitializer(initializer: KtClassInitializer) {
        super.visitClassInitializer(initializer)
        val segments = initializer.containingKtFile.packageFqName.pathSegments().map(Name::asString)
        if (!isDomainModelPackage(segments, allTechnologyWords)) return
        val statements = (initializer.body as? KtBlockExpression)?.statements.orEmpty()
        statements
            .filterNot(::isInvariantCheck)
            .forEach { statement ->
                val message = "Keep only require, requireNotNull, check and checkNotNull calls in the init block " +
                    "of a model type: move '${statement.text.lineSequence().first()}' to a rule in util " +
                    "(domain-shape.kt.md, Model shape)."
                report(Finding(Entity.from(statement), message))
            }
    }

    private companion object {
        @JvmField
        val INVARIANT_CALLS = setOf(
            "require",
            "requireNotNull",
            "check",
            "checkNotNull"
        )

        const val DESCRIPTION =
            "An init block of a model type holds only require, requireNotNull, check and checkNotNull calls."
    }
}

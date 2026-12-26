package ru.astrainteractive.klibs.rules.core.unit.model

public data class UnitContext(
    val kind: UnitKind,
    val platform: Boolean,
    val host: Boolean,
    val publishedLibrary: Boolean,
    val technologyWords: Set<String>,
    val compilations: List<Compilation>,
    val disabledRules: Map<String, String>,
    val allowedDependencies: Map<String, String>
) {
    public constructor(
        kind: UnitKind,
        publishedLibrary: Boolean,
        technologyWords: Set<String>,
        compilations: List<Compilation>
    ) : this(
        kind = kind,
        platform = false,
        host = false,
        publishedLibrary = publishedLibrary,
        technologyWords = technologyWords,
        compilations = compilations,
        disabledRules = emptyMap(),
        allowedDependencies = emptyMap()
    )

    init {
        require(!platform || kind == UnitKind.IMPL || kind == UnitKind.CORE) {
            "Only IMPL and CORE roles may set platform = true, got $kind"
        }
        require(!host || kind == UnitKind.UI) {
            "Only UI role may set host = true, got $kind"
        }
        require(disabledRules.keys.all { name -> RuleId.entries.any { rule -> rule.ruleName == name } }) {
            "Unknown rule in disabledRules: ${disabledRules.keys}"
        }
        require(disabledRules.values.all(String::isNotBlank)) {
            "Disabled rule requires a reason"
        }
        require(
            allowedDependencies.keys.all { path ->
                path.startsWith(":") && path != ":" && path.split(":").drop(1).all(String::isNotBlank)
            }
        ) {
            "Expected an absolute non-root Gradle project path in allowedDependencies: ${allowedDependencies.keys}"
        }
        require(allowedDependencies.values.all(String::isNotBlank)) {
            "Dependency allowance requires a reason"
        }
    }

    /** [sourceSets] are visible through association; [compiledSourceSets] belong to this compilation. */
    public data class Compilation(
        val name: String,
        val sourceSets: Map<String, Set<String>>,
        val test: Boolean,
        val compose: Boolean?,
        val projectDependencies: Set<String>,
        val compiledSourceSets: Map<String, Set<String>>
    ) {
        public constructor(
            name: String,
            sourceSets: Map<String, Set<String>>,
            test: Boolean,
            compose: Boolean?,
            projectDependencies: Set<String>
        ) : this(name, sourceSets, test, compose, projectDependencies, sourceSets)
    }

    internal companion object {
        const val TRANSPORT_VERSION = 5
    }
}

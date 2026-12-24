package ru.astrainteractive.klibs.rules.konsist.check.konsist

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoBaseDeclaration
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.declaration.KoInterfaceDeclaration
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.core.unit.util.isCompose
import ru.astrainteractive.klibs.rules.konsist.check.model.DeclarationOrigin
import ru.astrainteractive.klibs.rules.konsist.check.model.ExternalOrigin
import ru.astrainteractive.klibs.rules.konsist.check.model.FileOrigin
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.check.model.util.importedName
import ru.astrainteractive.klibs.rules.konsist.check.model.util.nestedDataTypeNames
import ru.astrainteractive.klibs.rules.konsist.check.model.util.packageName
import ru.astrainteractive.klibs.rules.konsist.check.model.util.topLevelNames
import ru.astrainteractive.klibs.rules.konsist.layout.model.Kind
import ru.astrainteractive.klibs.rules.konsist.layout.model.Placement
import ru.astrainteractive.klibs.rules.konsist.layout.model.UnitLayout
import ru.astrainteractive.klibs.rules.konsist.layout.model.Vocabulary
import java.io.File

/**
 * The parsed sources of one build unit, with the layout its checks judge them by.
 *
 * @property unitPath the Gradle path of the unit (`:modules:core:api`), `null` when it was not given
 * @property mainDirectories the main source directories as given, one per source set
 */
internal class UnitSources(
    val kind: UnitKind,
    val layout: UnitLayout,
    val unitPath: String?,
    val mainDirectories: List<File>,
    val mainFiles: List<KoFileDeclaration>,
    val testFiles: List<KoFileDeclaration>,
    val dependencyFiles: List<KoFileDeclaration>,
    val androidNamespace: String?,
    val configuredTechnologyWords: Set<String>,
    private val mainSourceSets: Map<String, File>,
    private val testSourceSets: Map<String, File>,
    private val projectDirectory: File,
    val context: UnitContext
) {
    /**
     * The files of the units this one depends on that sit in a `model` package outside any technology package: the
     * models a type of this unit may copy or extend.
     */
    val dependencyModelFiles: List<KoFileDeclaration> by lazy {
        dependencyFiles.filter { file ->
            val segments = file.packageName.split('.')
            val kinds = segments.map { segment -> Kind.fromSegment(segment, layout.vocabulary) }
            Kind.MODEL in kinds && Kind.IMPLEMENTATION !in kinds
        }
    }

    /**
     * The fully qualified names of the data types nested in the contract interfaces of the main sources: the one
     * part of a contract that `util` may use.
     */
    val contractDataTypes: Set<String> by lazy {
        mainFiles.filter { file -> placementOf(file)?.kind == Kind.CONTRACT }
            .flatMap { file -> file.interfaces(includeNested = true) }
            .flatMap(KoInterfaceDeclaration::nestedDataTypeNames)
            .toSet()
    }

    /**
     * The package of every top-level declaration of the main sources, by its fully qualified name.
     */
    private val packageByQualifiedName: Map<String, String> by lazy {
        buildMap {
            mainFiles.forEach { file ->
                file.topLevelNames().forEach { name -> put(qualify(file.packageName, name), file.packageName) }
            }
        }
    }

    fun isComposeFile(file: KoFileDeclaration): Boolean? = context.isCompose(File(file.path))

    private fun qualify(packageName: String, name: String): String {
        return if (packageName.isEmpty()) name else "$packageName.$name"
    }

    fun relativePath(file: KoFileDeclaration): String {
        return File(file.path).relativeTo(projectDirectory).invariantSeparatorsPath
    }

    fun createViolation(
        rule: String,
        file: KoFileDeclaration,
        declaration: KoBaseDeclaration,
        subject: String,
        message: String
    ): Violation {
        val origin = DeclarationOrigin(declaration, relativePath(file))
        return Violation(
            rule,
            subject,
            message,
            origin
        )
    }

    fun createViolation(
        rule: String,
        file: KoFileDeclaration,
        subject: String,
        message: String
    ): Violation {
        val origin = FileOrigin(file, relativePath(file))
        return Violation(
            rule,
            subject,
            message,
            origin
        )
    }

    fun createExternalViolation(
        rule: String,
        path: String,
        subject: String,
        message: String
    ): Violation {
        return Violation(
            rule,
            subject,
            message,
            ExternalOrigin(path)
        )
    }

    fun placementOf(file: KoFileDeclaration): Placement? = layout.placementOf(file.packageName)

    private fun sourceSetOf(file: KoFileDeclaration, sourceSets: Map<String, File>): String? {
        return sourceSets.entries.singleOrNull { entry -> File(file.path).startsWith(entry.value) }?.key
    }

    fun mainSourceSetOf(file: KoFileDeclaration): String? = sourceSetOf(file, mainSourceSets)

    fun testSourceSetOf(file: KoFileDeclaration): String? = sourceSetOf(file, testSourceSets)

    /**
     * Resolves an import of the main sources to the package that declares it, trying shorter prefixes for an
     * import of a nested declaration; `null` for anything declared outside the unit.
     */
    fun packageOfImport(importName: String): String? {
        if (importName.endsWith(".*")) {
            return importName.removeSuffix(".*").takeIf { packageName -> layout.placementOf(packageName) != null }
        }
        return generateSequence(importName) { name -> name.substringBeforeLast('.', "").ifEmpty { null } }
            .firstNotNullOfOrNull { name -> packageByQualifiedName[name] }
    }

    companion object {
        private val COMPOSE_PACKAGE_PREFIXES = listOf("androidx.compose.", "org.jetbrains.compose.")

        fun isComposeImport(importedName: String): Boolean {
            return COMPOSE_PACKAGE_PREFIXES.any(importedName::startsWith)
        }

        private fun commonPrefix(packages: Collection<String>): List<String> {
            val split = packages.map { packageName -> packageName.split('.') }
            val shortest = split.minOf(List<String>::size)
            return (0 until shortest)
                .takeWhile { index -> split.all { segments -> segments[index] == split.first()[index] } }
                .map { index -> split.first()[index] }
        }

        /**
         * The segment sequences the unit path may leave in the root package, most specific first. The last path
         * segment is tried whole, joined and with trailing parts dropped (`integration-papi` gives
         * `[integration, papi]`, `[integrationpapi]`, `[integration]`), each first with its parent segments in
         * front (`:modules:data:dao` tries `[data, dao]` before `[dao]`).
         */
        internal fun unitNameCandidates(unitPath: String): List<List<String>> {
            val pathSegments = unitPath.split(':').filter(String::isNotEmpty)
            val parents = pathSegments.dropLast(1)
            val parts = pathSegments.lastOrNull().orEmpty().split('-').filter(String::isNotEmpty)
            val shortened = (parts.size - 1 downTo 1).map(parts::take)
            val tails = listOf(parts, listOf(parts.joinToString(""))) + shortened
            return tails.filter(List<String>::isNotEmpty).flatMap { tail ->
                (parents.size downTo 0).map { count -> parents.takeLast(count) + tail }
            }
        }

        private fun firstEndOf(prefix: List<String>, sequence: List<String>): Int? {
            return (0..prefix.size - sequence.size)
                .firstOrNull { start -> prefix.subList(start, start + sequence.size) == sequence }
                ?.let { start -> start + sequence.size }
        }

        private fun detectRootPackage(packages: Collection<String>, unitPath: String?, vocabulary: Vocabulary): String {
            if (packages.isEmpty()) return ""
            val prefix = commonPrefix(packages)
            val unitEnd = unitPath?.let { path ->
                unitNameCandidates(path).firstNotNullOfOrNull { sequence -> firstEndOf(prefix, sequence) }
            }
            if (unitEnd != null) return prefix.take(unitEnd).joinToString(".")
            val lastKind = prefix.lastOrNull()?.let { segment -> Kind.fromSegment(segment, vocabulary) }
            val isSingleKindPackage = packages.toSet().size == 1 && lastKind != null
            val root = if (isSingleKindPackage) prefix.dropLast(1) else prefix
            return root.joinToString(".")
        }

        /**
         * @param rootPackage the unit's root package; when `null`, the common package of [packages] cut after
         * the segments that match the unit's name in [unitPath] (`:modules:event-bukkit` ends at `event`)
         */
        @Suppress("CompanionFactoryFunction")
        internal fun createUnitLayout(
            packages: Collection<String>,
            rootPackage: String?,
            unitPath: String?,
            unitKind: UnitKind,
            vocabulary: Vocabulary
        ): UnitLayout {
            val root = rootPackage ?: detectRootPackage(
                packages,
                unitPath,
                vocabulary
            )
            return UnitLayout(
                root,
                unitKind,
                vocabulary
            )
        }

        private fun parse(directories: List<File>): List<KoFileDeclaration> {
            val existing = directories.filter(File::isDirectory)
            if (existing.isEmpty()) return emptyList()
            return Konsist.scopeFromExternalDirectories(existing.map(File::getAbsolutePath)).files
        }

        /**
         * @param unitPath the Gradle path of the unit, used to find its root package when [rootPackage] is `null`
         */
        fun load(
            kind: UnitKind,
            rootPackage: String?,
            unitPath: String?,
            mainDirectories: List<File>,
            testDirectories: List<File>,
            mainSourceSets: Map<String, File>,
            testSourceSets: Map<String, File>,
            projectDirectory: File,
            vocabulary: Vocabulary,
            dependencyDirectories: List<File>,
            androidNamespace: String?,
            context: UnitContext? = null,
            publishedLibrary: Boolean = false
        ): UnitSources {
            require(context == null || context.kind == kind) {
                "The --unit-kind and --unit-context roles disagree"
            }
            val effectiveVocabulary = vocabulary.copy(
                technologyWords = vocabulary.technologyWords + context?.technologyWords.orEmpty()
            )
            val mainFiles = parse(mainDirectories)
            val packages = mainFiles.map(KoFileDeclaration::packageName).distinct()
            val layout = createUnitLayout(
                packages,
                rootPackage,
                unitPath,
                kind,
                effectiveVocabulary
            )
            return UnitSources(
                kind = kind,
                layout = layout,
                unitPath = unitPath,
                mainDirectories = mainDirectories,
                mainFiles = mainFiles,
                testFiles = parse(testDirectories),
                dependencyFiles = parse(dependencyDirectories),
                androidNamespace = androidNamespace,
                configuredTechnologyWords = vocabulary.technologyWords,
                mainSourceSets = mainSourceSets,
                testSourceSets = testSourceSets,
                projectDirectory = projectDirectory,
                context = context ?: UnitContext(
                    kind,
                    null,
                    publishedLibrary,
                    effectiveVocabulary.technologyWords,
                    emptyList()
                )
            )
        }
    }
}

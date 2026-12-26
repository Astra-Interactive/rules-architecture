@file:Suppress("TooManyFunctions")

package ru.astrainteractive.klibs.rules.gradle.linter.util

import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.Dependency
import org.gradle.api.artifacts.ExternalModuleDependency
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.file.FileCollection
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinSingleTargetExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.Framework
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import ru.astrainteractive.klibs.rules.core.unit.model.RuleId
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.core.unit.model.UnitRole
import ru.astrainteractive.klibs.rules.gradle.linter.extension.model.LinterExtension
import ru.astrainteractive.klibs.rules.gradle.linter.model.AndroidVariantSources
import ru.astrainteractive.klibs.rules.gradle.linter.model.UnitBuild
import ru.astrainteractive.klibs.rules.gradle.linter.model.VersionCatalogSection
import ru.astrainteractive.klibs.rules.gradle.util.hasKotlinPlugin
import ru.astrainteractive.klibs.rules.structure.unit.structure.isPlatformUnitName
import ru.astrainteractive.klibs.rules.structure.unit.structure.isTechnologyUnitName
import java.io.File

private val ENTRY_POINT_PLUGIN_IDS = listOf("application", "com.android.application")

private val API_UNIT_NAMES = setOf(
    "api",
    "contract",
    "dao"
)

private val UNIT_DEPENDENCY_RULES = listOf(
    RuleId.UNIT_DEPENDENCY,
    RuleId.API_UNIT_DEPENDENCY,
    RuleId.TECHNOLOGY_DEPENDENCY
)

private val PRODUCTION_CONFIGURATION_SUFFIXES = listOf(
    "implementation",
    "api",
    "compileOnly",
    "runtimeOnly"
)

private fun Project.isEntryPointByConvention(): Boolean {
    return ENTRY_POINT_PLUGIN_IDS
        .any(pluginManager::hasPlugin)
        .or(path.startsWith(":instances:"))
}

internal fun Project.explicitApiMode(): String? {
    return when (extensions.findByType(KotlinBaseExtension::class.java)?.explicitApi) {
        ExplicitApiMode.Strict -> "strict"
        ExplicitApiMode.Warning -> "warning"
        else -> null
    }
}

internal fun Project.isPublishedLibrary(): Boolean {
    return pluginManager.hasPlugin("maven-publish")
}

internal fun Project.detectUnitRole(technologyWords: Set<String> = emptySet()): UnitRole {
    if (isEntryPointByConvention()) return UnitRole.EntryPoint()
    val unitName = path.substringAfterLast(':')
    val segments = path.split(':')
    if (UnitKind.CORE.cliName in segments) {
        return UnitRole.Core(platform = isPlatformUnitName(unitName))
    }
    return when {
        unitName in API_UNIT_NAMES -> UnitRole.Api()
        unitName == UnitKind.FAKE.cliName -> UnitRole.Fake()
        isTechnologyUnitName(unitName) || unitName in technologyWords -> UnitRole.Technology()
        isPlatformUnitName(unitName) -> UnitRole.Impl(platform = true)
        else -> UnitRole.Impl(platform = false)
    }
}

private fun Project.kotlinCompilations(): List<KotlinCompilation<*>> {
    if (!hasKotlinPlugin()) return emptyList()
    return when (val kotlin = extensions.findByName("kotlin")) {
        is KotlinMultiplatformExtension -> kotlin.targets.flatMap { target -> target.compilations }
        is KotlinSingleTargetExtension<*> -> kotlin.target.compilations.toList()
        else -> emptyList()
    }
}

internal fun Project.registerAndroidVariantSources(): MutableList<AndroidVariantSources> {
    val variants = mutableListOf<AndroidVariantSources>()
    pluginManager.withPlugin("com.android.application") {
        extensions.getByType(ApplicationAndroidComponentsExtension::class.java).onVariants { variant ->
            variant.sources.kotlin?.all?.let { directories ->
                variants.add(AndroidVariantSources(variant.name, directories))
            }
        }
    }
    return variants
}

private fun platformNameOf(target: KotlinTarget): String {
    return if (target is KotlinNativeTarget) {
        "native-${target.konanTarget.name}"
    } else {
        target.platformType.name
    }
}

private fun Project.readVisibleSourceSets(compilation: KotlinCompilation<*>): Map<String, Set<String>> {
    val buildPath = layout.buildDirectory.get().asFile.toPath()
    val visible = compilation.allAssociatedCompilations + compilation
    return buildMap {
        visible.flatMap { associated -> associated.allKotlinSourceSets }.forEach { sourceSet ->
            val directories = sourceSet.kotlin.srcDirs
                .filterNot { directory -> directory.toPath().startsWith(buildPath) }
                .map(File::getAbsolutePath)
                .toSet()
            put(sourceSet.name, directories)
        }
    }
}

private fun isComposeGroup(group: String?): Boolean {
    return group != null && (group.startsWith("androidx.compose.") || group.startsWith("org.jetbrains.compose."))
}

private fun resolveComposeCapability(configuration: Configuration, resolveCompose: Boolean): Boolean? {
    if (!resolveCompose) {
        return true.takeIf {
            configuration.allDependencies.any { dependency -> isComposeGroup(dependency.group) }
        }
    }
    return configuration.incoming.resolutionResult.allComponents.any { component ->
        val id = component.id as? ModuleComponentIdentifier ?: return@any false
        isComposeGroup(id.group)
    }
}

@OptIn(ExperimentalKotlinGradlePluginApi::class)
private fun Project.readCompilation(
    compilation: KotlinCompilation<*>,
    resolveCompose: Boolean
): UnitContext.Compilation {
    val sourceSets = readVisibleSourceSets(compilation)
    val compiledNames = compilation.allKotlinSourceSets.map { sourceSet -> sourceSet.name }.toSet()
    val configuration = configurations.getByName(compilation.compileDependencyConfigurationName)
    val dependencies = configuration.allDependencies.withType(ProjectDependency::class.java)
        .map(ProjectDependency::getPath)
        .filter { dependency -> dependency != path }
        .toSet()
    val target = compilation.target
    return UnitContext.Compilation(
        "${platformNameOf(target)}:${target.name}:${compilation.name}",
        sourceSets,
        compilation.name.contains("test", ignoreCase = true),
        resolveComposeCapability(configuration, resolveCompose),
        dependencies,
        sourceSets.filterKeys(compiledNames::contains)
    )
}

private fun isProductionConfiguration(name: String): Boolean {
    return PRODUCTION_CONFIGURATION_SUFFIXES
        .any { suffix -> name.endsWith(suffix, ignoreCase = true) }
        .and(!name.contains("test", ignoreCase = true))
}

internal fun Project.productionProjectDependencies(): Set<String> {
    return configurations
        .filter { configuration -> isProductionConfiguration(configuration.name) }
        .flatMap { configuration -> configuration.dependencies.withType(ProjectDependency::class.java) }
        .map(ProjectDependency::getPath)
        .filter { dependencyPath -> dependencyPath != path }
        .toSet()
}

private fun isTestDependencyConfiguration(name: String): Boolean {
    return PRODUCTION_CONFIGURATION_SUFFIXES
        .any { suffix -> name.endsWith(suffix, ignoreCase = true) }
        .and(name.contains("test", ignoreCase = true))
}

private fun isTestFixturesDependency(dependency: ProjectDependency): Boolean {
    return dependency.requestedCapabilities.any { capability ->
        capability.name.endsWith("-test-fixtures")
    }
}

internal fun Project.testProjectDependencies(): Set<String> {
    return configurations
        .filter { configuration -> isTestDependencyConfiguration(configuration.name) }
        .flatMap { configuration -> configuration.dependencies.withType(ProjectDependency::class.java) }
        .filterNot(::isTestFixturesDependency)
        .map(ProjectDependency::getPath)
        .filter { dependencyPath -> dependencyPath != path }
        .toSet()
        .minus(productionProjectDependencies())
}

private fun Project.hasDeclaredProductionCompose(): Boolean {
    return configurations
        .filter { configuration -> isProductionConfiguration(configuration.name) }
        .any { configuration -> configuration.allDependencies.any { dependency -> isComposeGroup(dependency.group) } }
}

private fun Project.androidCompilations(variants: List<AndroidVariantSources>): List<UnitContext.Compilation> {
    val buildDirectory = layout.buildDirectory.get().asFile.toPath()
    val compose = true.takeIf { hasDeclaredProductionCompose() }
    return variants.map { variant ->
        val directories = variant.kotlinDirectories.get()
            .map { directory -> directory.asFile }
            .filterNot { directory -> directory.toPath().startsWith(buildDirectory) }
            .map(File::getAbsolutePath)
            .toSet()
        UnitContext.Compilation(
            "android:android:${variant.name}",
            mapOf(variant.name to directories),
            false,
            compose,
            productionProjectDependencies()
        )
    }
}

private fun isApiConfiguration(name: String): Boolean {
    val isApi = name == "api" || name.endsWith("Api")
    return isApi && !name.contains("test", ignoreCase = true)
}

private fun dependencyNotation(dependency: Dependency): String {
    return (dependency as? ProjectDependency)?.path ?: "${dependency.group}:${dependency.name}"
}

private fun isStandardLibrary(dependency: Dependency): Boolean {
    return dependency.group == "org.jetbrains.kotlin" && dependency.name.startsWith("kotlin-stdlib")
}

private fun Project.apiDependencies(): List<String> {
    return configurations
        .filter { configuration -> isApiConfiguration(configuration.name) }
        .flatMap { configuration ->
            configuration.dependencies
                .filterNot { dependency -> dependency.group == null && dependency.name == "unspecified" }
                .filterNot(::isStandardLibrary)
                .map { dependency -> "${configuration.name}: ${dependencyNotation(dependency)}" }
        }
        .sorted()
}

private fun Configuration.dependencyClosure(): Set<Dependency> {
    return dependencies.plus(extendsFrom.flatMap(Configuration::dependencyClosure)).toSet()
}

private fun Project.exportedDependencies(): Set<String> {
    if (!pluginManager.hasPlugin("org.jetbrains.kotlin.multiplatform")) return emptySet()
    val kotlin = extensions.findByType(KotlinMultiplatformExtension::class.java) ?: return emptySet()
    val exportNames = kotlin.targets.withType(KotlinNativeTarget::class.java)
        .flatMap { target -> target.binaries.withType(Framework::class.java) }
        .map(Framework::exportConfigurationName)
        .toSet()
    return configurations
        .filter { configuration -> configuration.name in exportNames }
        .flatMap(Configuration::dependencyClosure)
        .map(::dependencyNotation)
        .toSet()
}

private fun Project.externalProductionDependencies(): List<String> {
    return configurations
        .filter { configuration -> isProductionConfiguration(configuration.name) }
        .flatMap { configuration -> configuration.dependencies.withType(ExternalModuleDependency::class.java) }
        .map { dependency -> "${dependency.group}:${dependency.name}" }
        .distinct()
        .sorted()
}

private fun Project.sourceSetConfigurationOrigins(): Map<String, String> {
    val kotlinSourceSets = when (val kotlin = extensions.findByName("kotlin")) {
        is KotlinMultiplatformExtension -> kotlin.sourceSets.toList()
        is KotlinSingleTargetExtension<*> -> kotlin.sourceSets.toList()
        else -> emptyList()
    }
    val sourceSetConfigurations = buildMap {
        kotlinSourceSets.forEach { sourceSet ->
            listOf(
                sourceSet.apiConfigurationName,
                sourceSet.implementationConfigurationName,
                sourceSet.compileOnlyConfigurationName,
                sourceSet.runtimeOnlyConfigurationName
            ).forEach { configuration -> put(configuration, sourceSet.name) }
        }
    }
    return buildMap {
        extensions.findByType(JavaPluginExtension::class.java)?.sourceSets?.forEach { sourceSet ->
            listOf(
                sourceSet.apiConfigurationName,
                sourceSet.implementationConfigurationName,
                sourceSet.compileOnlyConfigurationName,
                sourceSet.runtimeOnlyConfigurationName
            ).forEach { configuration -> put(configuration, sourceSet.name) }
        }
        putAll(sourceSetConfigurations)
    }
}

private fun toCompilationUse(compilation: KotlinCompilation<*>): UnitBuild.CompilationUse {
    val target = compilation.target
    return UnitBuild.CompilationUse(
        target = target.name,
        compilation = compilation.name,
        platform = platformNameOf(target),
        test = compilation.name.contains("test", ignoreCase = true)
    )
}

private fun readConfigurationDependencies(
    configuration: Configuration,
    compilations: List<KotlinCompilation<*>>,
    origins: Map<String, String>
): List<UnitBuild.ExternalDependency> {
    val sourceSet = origins[configuration.name]
    val consumers = compilations.filter { compilation ->
        compilation.allKotlinSourceSets.any { candidate -> candidate.name == sourceSet }
    }
    val production = if (sourceSet != null && consumers.isNotEmpty()) {
        consumers.any { compilation -> !compilation.name.contains("test", ignoreCase = true) }
    } else {
        isProductionConfiguration(configuration.name)
    }
    val isTest = consumers.any { compilation -> compilation.name.contains("test", ignoreCase = true) }
    val targetCompilations = consumers.map(::toCompilationUse).toSet()
    return configuration.dependencies.withType(ExternalModuleDependency::class.java).map { dependency ->
        UnitBuild.ExternalDependency(
            coordinate = "${dependency.group}:${dependency.name}",
            configuration = configuration.name,
            sourceSet = sourceSet,
            production = production,
            test = isTest,
            targetCompilations = targetCompilations
        )
    }
}

private fun Project.externalDependencyDeclarations(): List<UnitBuild.ExternalDependency> {
    val compilations = kotlinCompilations()
    val origins = sourceSetConfigurationOrigins()
    return configurations
        .flatMap { configuration -> readConfigurationDependencies(configuration, compilations, origins) }
        .sortedWith(compareBy(UnitBuild.ExternalDependency::configuration, UnitBuild.ExternalDependency::coordinate))
}

internal fun Project.hasMikroCoreInCatalog(): Boolean {
    val catalogs = extensions.findByType(VersionCatalogsExtension::class.java) ?: return false
    return catalogs.any { catalog ->
        catalog.libraryAliases.any { alias ->
            val library = catalog.findLibrary(alias).orElse(null) ?: return@any false
            library.get().module.name == "mikro-core"
        }
    }
}

internal fun Project.readVersionCatalogSections(): List<VersionCatalogSection> {
    val catalogs = extensions.findByType(VersionCatalogsExtension::class.java) ?: return emptyList()
    return catalogs.flatMap { catalog ->
        listOf(
            VersionCatalogSection(
                catalogName = catalog.name,
                table = VersionCatalogSection.Table.LIBRARIES,
                aliases = catalog.libraryAliases
            ),
            VersionCatalogSection(
                catalogName = catalog.name,
                table = VersionCatalogSection.Table.PLUGINS,
                aliases = catalog.pluginAliases
            ),
            VersionCatalogSection(
                catalogName = catalog.name,
                table = VersionCatalogSection.Table.BUNDLES,
                aliases = catalog.bundleAliases
            )
        )
    }
}

internal fun Project.findUnitTechnologyWords(extension: LinterExtension): Provider<Set<String>> {
    val libraryWords = provider { findTechnologyWords(externalProductionDependencies()) }
    return extension.technologyWords.zip(libraryWords) { projectWords, words -> projectWords + words }
}

internal fun Project.readUnitContext(
    extension: LinterExtension,
    resolveCompose: Boolean = true,
    androidVariants: List<AndroidVariantSources> = emptyList()
): UnitContext {
    val technologies = findUnitTechnologyWords(extension).get()
    val compilations = kotlinCompilations()
        .map { compilation -> readCompilation(compilation, resolveCompose) }
        .ifEmpty { androidCompilations(androidVariants) }
    val detected = detectUnitRole(technologies)
    val configuredKind = extension.configuredUnitKind
    val context = UnitContext(
        kind = configuredKind ?: detected.kind,
        platform = if (configuredKind != null) extension.configuredPlatform else detected.platform,
        host = if (configuredKind != null) extension.configuredHost else detected.host,
        publishedLibrary = isPublishedLibrary(),
        technologyWords = technologies,
        compilations = compilations,
        disabledRules = extension.configuredDisabledRules,
        allowedDependencies = extension.configuredAllowedDependencies
    )
    val checksProperty = "klibs.rules.unitDependencyChecks"
    val dependencyChecks = providers.gradleProperty(checksProperty).map(String::toBooleanStrict).getOrElse(true)
    if (dependencyChecks) return context
    return context.withDisabledRules(UNIT_DEPENDENCY_RULES, "Turned off by $checksProperty=false")
}

internal fun Project.readUnitBuild(unitContext: UnitContext): UnitBuild {
    val isKotlin = hasKotlinPlugin()
    return UnitBuild(
        unitKind = unitContext.kind,
        platform = unitContext.platform,
        isMultiplatform = pluginManager.hasPlugin("org.jetbrains.kotlin.multiplatform"),
        apiDependencies = apiDependencies(),
        exportedDependencies = exportedDependencies(),
        isPublished = isPublishedLibrary(),
        isKotlin = isKotlin,
        explicitApiMode = if (isKotlin) explicitApiMode() else null,
        platformDependencies = externalProductionDependencies(),
        externalDependencies = externalDependencyDeclarations()
    )
}

internal fun Project.dependencyInputs(): List<FileCollection> {
    val root = isolated.rootProject.projectDirectory.asFile
    return productionProjectDependencies().map { path ->
        fileTree(File(root, path.removePrefix(":").replace(':', '/'))) { tree ->
            tree.include("src/**/*.kt")
            tree.exclude("src/*[Tt]est*/**", "**/build/**")
        }
    }
}

internal fun Project.androidNamespace(): String? {
    val android = extensions.findByName("android") ?: return null
    val getter = android.javaClass.methods
        .firstOrNull { method -> method.name == "getNamespace" && method.parameterCount == 0 }
        ?: return null
    return getter.invoke(android) as? String
}

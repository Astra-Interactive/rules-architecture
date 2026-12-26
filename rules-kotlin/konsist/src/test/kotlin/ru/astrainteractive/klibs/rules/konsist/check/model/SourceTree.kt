package ru.astrainteractive.klibs.rules.konsist.check.model

import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.layout.model.Vocabulary
import java.io.File

internal class SourceTree(
    private val projectDirectory: File,
    private val androidNamespace: String? = null
) {
    val mainDirectory: File = File(projectDirectory, "src/main/kotlin")
    val testDirectory: File = File(projectDirectory, "src/test/kotlin")
    private val dependencyDirectory: File = File(projectDirectory, "dependency/src/main/kotlin")

    private fun write(directory: File, packageName: String, fileName: String, code: String): SourceTree {
        val file = File(directory, "${packageName.replace('.', '/')}/$fileName")
        file.parentFile.mkdirs()
        val content = buildString {
            appendLine("package $packageName")
            appendLine()
            appendLine(code.trimIndent())
        }
        file.writeText(content)
        return this
    }

    fun main(packageName: String, fileName: String, code: String): SourceTree {
        return write(
            mainDirectory,
            packageName,
            fileName,
            code
        )
    }

    fun dependency(path: String, code: String): SourceTree {
        return write(
            dependencyDirectory,
            path.substringBefore('/'),
            path.substringAfter('/'),
            code
        )
    }

    fun test(packageName: String, fileName: String, code: String): SourceTree {
        return write(
            testDirectory,
            packageName,
            fileName,
            code
        )
    }

    fun main(path: String, code: String): SourceTree {
        return main(
            packageName = path.substringBefore('/'),
            fileName = path.substringAfter('/'),
            code = code
        )
    }

    fun test(path: String, code: String): SourceTree {
        return test(
            packageName = path.substringBefore('/'),
            fileName = path.substringAfter('/'),
            code = code
        )
    }

    fun main(sourceSet: String, packageName: String, fileName: String, code: String): SourceTree {
        return write(
            File(projectDirectory, "src/$sourceSet/kotlin"),
            packageName,
            fileName,
            code
        )
    }

    fun test(sourceSet: String, packageName: String, fileName: String, code: String): SourceTree {
        return write(
            File(projectDirectory, "src/$sourceSet/kotlin"),
            packageName,
            fileName,
            code
        )
    }

    private fun sourceContext(
        kind: UnitKind,
        mainName: String,
        testName: String,
        platform: Boolean,
        host: Boolean,
        library: Boolean,
        compose: Boolean
    ): UnitContext {
        val main = mapOf(mainName to setOf(File(projectDirectory, "src/$mainName/kotlin").absolutePath))
        val test = main + mapOf(testName to setOf(File(projectDirectory, "src/$testName/kotlin").absolutePath))
        return UnitContext(
            kind = kind,
            platform = platform,
            host = host,
            publishedLibrary = library,
            technologyWords = emptySet(),
            compilations = listOf(
                UnitContext.Compilation(
                    "main",
                    main,
                    false,
                    compose,
                    emptySet()
                ),
                UnitContext.Compilation(
                    "test",
                    test,
                    true,
                    compose,
                    emptySet()
                )
            ),
            disabledRules = emptyMap(),
            allowedDependencies = emptyMap()
        )
    }

    fun loadSourceSets(kind: UnitKind, mainSourceSet: String, testSourceSet: String): UnitSources {
        val vocabulary = NO_PROJECT_WORDS
        val main = File(projectDirectory, "src/$mainSourceSet/kotlin")
        val test = File(projectDirectory, "src/$testSourceSet/kotlin")
        return UnitSources.load(
            kind = kind,
            rootPackage = null,
            unitPath = null,
            mainDirectories = listOf(main),
            testDirectories = listOf(test),
            mainSourceSets = mapOf(mainSourceSet to main),
            testSourceSets = mapOf(testSourceSet to test),
            projectDirectory = projectDirectory,
            vocabulary = vocabulary,
            dependencyDirectories = listOf(dependencyDirectory),
            androidNamespace = androidNamespace,
            context = sourceContext(
                kind = kind,
                mainName = mainSourceSet,
                testName = testSourceSet,
                platform = false,
                host = false,
                library = false,
                compose = false
            )
        )
    }

    fun loadMultipleSourceSets(kind: UnitKind, context: UnitContext, vararg sourceSetNames: String): UnitSources {
        val sourceSets = sourceSetNames.associateWith { name -> File(projectDirectory, "src/$name/kotlin") }
        return UnitSources.load(
            kind = kind,
            rootPackage = "x.core",
            unitPath = ":core",
            mainDirectories = sourceSets.values.toList(),
            testDirectories = emptyList(),
            mainSourceSets = sourceSets,
            testSourceSets = emptyMap(),
            projectDirectory = projectDirectory,
            vocabulary = NO_PROJECT_WORDS,
            dependencyDirectories = emptyList(),
            androidNamespace = androidNamespace,
            context = context
        )
    }

    fun load(
        kind: UnitKind,
        rootPackage: String? = null,
        unitPath: String? = null,
        vocabulary: Vocabulary = NO_PROJECT_WORDS,
        platform: Boolean = false,
        host: Boolean = false,
        publishedLibrary: Boolean = false,
        compose: Boolean = false,
        context: UnitContext? = sourceContext(
            kind = kind,
            mainName = "main",
            testName = "test",
            platform = platform,
            host = host,
            library = publishedLibrary,
            compose = compose
        )
    ): UnitSources {
        return UnitSources.load(
            kind = kind,
            rootPackage = rootPackage,
            unitPath = unitPath,
            mainDirectories = listOf(mainDirectory),
            testDirectories = listOf(testDirectory),
            mainSourceSets = mapOf("main" to mainDirectory),
            testSourceSets = mapOf("test" to testDirectory),
            projectDirectory = projectDirectory,
            vocabulary = vocabulary,
            dependencyDirectories = listOf(dependencyDirectory),
            androidNamespace = androidNamespace,
            context = context,
            publishedLibrary = publishedLibrary
        )
    }

    companion object {
        val NO_PROJECT_WORDS = Vocabulary(
            entryPointWords = emptySet(),
            technologyWords = emptySet(),
            extensionKinds = emptySet(),
            roleKinds = emptySet()
        )
    }
}

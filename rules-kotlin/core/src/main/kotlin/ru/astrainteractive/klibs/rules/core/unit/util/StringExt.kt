package ru.astrainteractive.klibs.rules.core.unit.util

import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException
import java.util.Base64

public fun String.toUnitKindOrNull(): UnitKind? = UnitKind.entries.find { kind -> kind.cliName == this }

private fun readStrings(input: DataInputStream): Set<String> {
    return List(input.readInt()) { input.readUTF() }.toSet()
}

private fun readReasons(input: DataInputStream): Map<String, String> {
    val count = input.readInt()
    require(count >= 0) { "Negative reason count in unit context transport" }
    return buildMap {
        repeat(count) {
            val target = input.readUTF()
            val reason = input.readUTF()
            require(target.isNotBlank()) { "Blank policy target in unit context transport" }
            require(reason.isNotBlank()) { "Blank policy reason for '$target'" }
            require(put(target, reason) == null) { "Duplicate policy target '$target'" }
        }
    }
}

private fun readSourceSets(input: DataInputStream): Map<String, Set<String>> {
    return buildMap {
        repeat(input.readInt()) {
            put(input.readUTF(), readStrings(input))
        }
    }
}

private fun readCompilation(input: DataInputStream): UnitContext.Compilation {
    val name = input.readUTF()
    val test = input.readBoolean()
    val compose = when (val capability = input.readUTF()) {
        "" -> null
        "true" -> true
        "false" -> false
        else -> error("Unknown Compose capability '$capability'")
    }
    val dependencies = readStrings(input)
    val sourceSets = readSourceSets(input)
    val compiledSourceSets = readSourceSets(input)
    return UnitContext.Compilation(
        name,
        sourceSets,
        test,
        compose,
        dependencies,
        compiledSourceSets
    )
}

private fun readUnitContext(input: DataInputStream): UnitContext {
    val version = input.readInt()
    require(version == UnitContext.TRANSPORT_VERSION) {
        "Unsupported unit context transport version $version, expected ${UnitContext.TRANSPORT_VERSION}"
    }
    val kindName = input.readUTF()
    val kind = requireNotNull(kindName.toUnitKindOrNull()) { "Unknown unit kind '$kindName'" }
    val platform = input.readBoolean()
    val host = input.readBoolean()
    val library = input.readBoolean()
    val technologies = readStrings(input)
    val compilations = List(input.readInt()) { readCompilation(input) }
    val disabledRules = readReasons(input)
    val allowedDependencies = readReasons(input)
    require(input.available() == 0) { "Trailing data in unit context transport" }
    return UnitContext(
        kind = kind,
        platform = platform,
        host = host,
        publishedLibrary = library,
        technologyWords = technologies,
        compilations = compilations,
        disabledRules = disabledRules,
        allowedDependencies = allowedDependencies
    )
}

public fun String.toUnitContext(): UnitContext {
    val bytes = Base64.getDecoder().decode(this)
    return try {
        DataInputStream(ByteArrayInputStream(bytes)).use(::readUnitContext)
    } catch (exception: IOException) {
        throw IllegalArgumentException("Corrupt or truncated unit context transport", exception)
    }
}

package ru.astrainteractive.klibs.rules.konsist.layout.model

import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind

internal class UnitLayout(
    val rootPackage: String,
    val unitKind: UnitKind,
    val vocabulary: Vocabulary,
    val platform: Boolean = false
) {
    fun segmentsBelowRoot(packageName: String): List<String>? {
        if (packageName == rootPackage) return emptyList()
        if (rootPackage.isEmpty()) return packageName.split('.')
        if (!packageName.startsWith("$rootPackage.")) return null
        return packageName.removePrefix("$rootPackage.").split('.')
    }

    fun placementOf(packageName: String): Placement? {
        val segments = segmentsBelowRoot(packageName) ?: return null
        val composableIndex = segments.indexOf(Kind.COMPOSABLE_WORD)
        val kindIndex = if (composableIndex >= 0) {
            composableIndex
        } else {
            segments.indexOfLast { segment -> Kind.fromSegment(segment, vocabulary) != null }
        }
        if (kindIndex < 0) {
            val isPlatformUnit = platform && (unitKind == UnitKind.IMPL || unitKind == UnitKind.CORE)
            val allowsConceptImplementations = unitKind == UnitKind.TECHNOLOGY || isPlatformUnit
            val kind = Kind.IMPLEMENTATION.takeIf { allowsConceptImplementations && segments.isNotEmpty() }
            return Placement(
                concepts = segments,
                kind = kind,
                kindWord = null,
                subKind = null,
                below = emptyList()
            )
        }
        val subKind = segments.getOrNull(kindIndex + 1)?.takeIf { kindIndex == composableIndex }
        val belowIndex = if (subKind == null) kindIndex + 1 else kindIndex + 2
        return Placement(
            concepts = segments.take(kindIndex),
            kind = Kind.fromSegment(segments[kindIndex], vocabulary),
            kindWord = segments[kindIndex],
            subKind = subKind,
            below = segments.drop(belowIndex)
        )
    }
}

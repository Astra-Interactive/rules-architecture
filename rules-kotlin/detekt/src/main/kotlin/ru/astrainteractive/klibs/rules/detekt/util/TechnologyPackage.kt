package ru.astrainteractive.klibs.rules.detekt.util

import ru.astrainteractive.klibs.rules.core.technology.util.isTechnologyName

private const val MODEL_SEGMENT = "model"
private val STORAGE_KINDS = setOf("entity", "table")

/**
 * Whether [segment] is a package named after a technology, the boundary where a library's own types are allowed.
 *
 * @param projectWords the project's own technology words, from the `technologyWords` setting of the rule
 */
internal fun isTechnologySegment(segment: String, projectWords: List<String>): Boolean {
    return isTechnologyName(segment) || segment in STORAGE_KINDS || segment in projectWords
}

/**
 * Whether [segments] name a domain `model` package: a `model` segment with no technology package above it, where a
 * technology keeps its own representation.
 *
 * @param projectWords the project's own technology words, from the `technologyWords` setting of the rule
 */
internal fun isDomainModelPackage(segments: List<String>, projectWords: List<String>): Boolean {
    val modelIndex = segments.indexOf(MODEL_SEGMENT)
    if (modelIndex < 0) return false
    return segments.take(modelIndex).none { segment -> isTechnologySegment(segment, projectWords) }
}

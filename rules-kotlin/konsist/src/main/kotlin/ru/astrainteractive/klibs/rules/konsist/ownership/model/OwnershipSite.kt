package ru.astrainteractive.klibs.rules.konsist.ownership.model

/**
 * A top-level declaration with where it sits. [file] is the unit path and the file path; [holder] is the qualified
 * name of a class, interface or object and null for the rest; [inUtil] marks a declaration of a `util` package;
 * [listed] a non-private function or extension property of it, the one the util report judges; [unusualForm] an
 * `operator` or `infix` function, used without its name; [publicApi] a declaration of default or `public`
 * visibility; [actual] an `actual` declaration, the platform side of an `expect` one, not an overload of it.
 */
internal data class OwnershipSite(
    val declaration: OwnershipDeclaration,
    val file: String,
    val holder: String?,
    val inUtil: Boolean,
    val listed: Boolean,
    val unusualForm: Boolean,
    val publicApi: Boolean,
    val actual: Boolean
)

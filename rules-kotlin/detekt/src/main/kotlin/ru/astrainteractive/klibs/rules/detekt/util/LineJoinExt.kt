package ru.astrainteractive.klibs.rules.detekt.util

private val LINE_BREAK = Regex("""\s*\n\s*""")
private const val GLUED_AFTER = "(["
private const val GLUED_BEFORE = ")]."

/**
 * This text with each line break and its indentation turned into the one space, or no space, that a one-line
 * form has: none after `(` or `[`, none before `)`, `]`, `.` and `?.`.
 */
internal fun String.joinWrappedLines(): String {
    return LINE_BREAK.replace(this) { match ->
        val before = getOrElse(match.range.first.minus(1)) { ' ' }
        val after = getOrElse(match.range.last.plus(1)) { ' ' }
        val isGlued = before in GLUED_AFTER || after in GLUED_BEFORE || startsWith("?.", match.range.last.plus(1))
        if (isGlued) "" else " "
    }
}

/**
 * The length of the line that holds the text from [start] to [end] once that text is replaced by one of
 * [joinedLength] characters: the line's head before [start] and its tail after [end].
 */
internal fun String.joinedLineLength(start: Int, end: Int, joinedLength: Int): Int {
    val lineStart = lastIndexOf('\n', start).plus(1)
    val lineEnd = indexOf('\n', end).let { index -> if (index < 0) length else index }
    return start.minus(lineStart).plus(joinedLength).plus(substring(end, lineEnd).trimEnd().length)
}

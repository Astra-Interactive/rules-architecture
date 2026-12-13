package ru.astrainteractive.klibs.rules.konsist.check.model.util

/**
 * Reads the text of a receiver type into a [ReceiverType] by recursive descent, so a nested function type, a
 * container of one, a parameter name or a redundant parenthesis is read at any depth. The text is read without
 * strings, characters and comments; a qualified name is read as its last segment and a backticked name without its
 * backticks. Modifiers before a type are skipped in any order: `suspend`, `in` and `out`, an annotation with its
 * use-site target, qualified name and argument list (the parenthesis directly after the name), `@[A B]`, and the
 * `context(...)` list of a context function type.
 */
internal class ReceiverTypeParser(text: String) {
    private val tokens = TOKEN.findAll(text.withoutNonCode()).toList()
    private var index = 0

    private fun peek(offset: Int = 0): String = tokens.getOrNull(index + offset)?.value.orEmpty()

    private fun accept(token: String): Boolean {
        if (peek() != token) return false
        index++
        return true
    }

    private fun skipBalanced(open: String, close: String) {
        var depth = 0
        do {
            if (peek() == open) depth++
            if (peek() == close) depth--
            index++
        } while (depth > 0 && index < tokens.size)
    }

    private fun skipAnnotation() {
        index++
        if (peek() == "[") return skipBalanced("[", "]")
        if (peek(1) == ":") index += 2
        index++
        while (peek() == ".") index += 2
        val isArgumentList = peek() == "(" && tokens[index].range.first == tokens[index - 1].range.last + 1
        if (isArgumentList) skipBalanced("(", ")")
    }

    private fun skipModifiers() {
        while (true) {
            when {
                peek() == ANNOTATION -> skipAnnotation()
                (peek() == SUSPEND || peek() in VARIANCE) && peek(1) != ":" -> index++
                peek() == CONTEXT && peek(1) == "(" -> {
                    index++
                    skipBalanced("(", ")")
                }
                else -> return
            }
        }
    }

    private fun parseItems(close: String): List<ReceiverType> {
        val items = mutableListOf<ReceiverType>()
        while (peek() != close && index < tokens.size) {
            skipModifiers()
            if (peek(1) == ":") index += 2
            items += parseType()
            accept(",")
        }
        accept(close)
        return items
    }

    private fun parseParenthesised(): ReceiverType {
        index++
        val items = parseItems(")")
        if (!accept(ARROW)) return items.firstOrNull() ?: NamedType("", emptyList())
        parseType()
        return FunctionType(null, items)
    }

    private fun parseNamed(): ReceiverType {
        var named = NamedType(peek().removeSurrounding(BACKTICK), emptyList())
        index++
        while (true) {
            if (accept("<")) named = NamedType(named.name, parseItems(">"))
            accept("?")
            if (peek() != "." || peek(1) == "(") break
            named = NamedType(peek(1).removeSurrounding(BACKTICK), emptyList())
            index += 2
        }
        if (!accept(".")) return named
        index++
        val parameters = parseItems(")")
        accept(ARROW)
        parseType()
        return FunctionType(named, parameters)
    }

    private fun parseType(): ReceiverType {
        skipModifiers()
        val type = if (peek() == "(") parseParenthesised() else parseNamed()
        while (peek() == "?") index++
        return type
    }

    fun parse(): ReceiverType = parseType()

    private companion object {
        const val ARROW = "->"
        const val ANNOTATION = "@"
        const val SUSPEND = "suspend"
        const val CONTEXT = "context"
        const val BACKTICK = "`"

        @JvmField
        val TOKEN = Regex("->|`[^`]*`|[\\p{L}\\p{N}_\\$]+|\\S")

        @JvmField
        val VARIANCE = setOf("in", "out")
    }
}

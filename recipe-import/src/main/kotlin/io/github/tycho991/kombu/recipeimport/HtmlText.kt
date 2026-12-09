package io.github.tycho991.kombu.recipeimport

/**
 * Plain text from the HTML snippets that recipe pages put into their JSON-LD texts (design D1): tags are removed,
 * line-breaking tags become line breaks, and entities are decoded.
 */
internal object HtmlText {
    private val LINE_BREAK = Regex("""(?i)<br\s*/?>|</(?:p|li|div|h[1-6])\s*>""")
    private val TAG = Regex("""<[a-zA-Z/!][^<>]*>""")
    private val ENTITY = Regex("""&(#[xX][0-9a-fA-F]{1,6}|#[0-9]{1,7}|[a-zA-Z][a-zA-Z0-9]{1,8});""")
    private val SPACES = Regex("""[ \t\u00A0\u2009\u202F]+""")
    private const val HEX = 16
    private val NAMED = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
        "auml" to "ä", "ouml" to "ö", "uuml" to "ü", "Auml" to "Ä", "Ouml" to "Ö", "Uuml" to "Ü", "szlig" to "ß",
        "eacute" to "é", "egrave" to "è", "agrave" to "à", "ccedil" to "ç", "deg" to "°", "times" to "×",
        "frac12" to "½", "frac14" to "¼", "frac34" to "¾", "ndash" to "–", "mdash" to "—", "hellip" to "…",
        "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”", "bdquo" to "„", "laquo" to "«",
        "raquo" to "»", "shy" to "",
    )

    /**
     * The lines of [html] as plain text, trimmed, with runs of spaces collapsed and blank lines dropped. Entities are
     * decoded after the tags are removed, and tags that decoding reveals are removed too, because some pages encode
     * their markup twice.
     */
    fun lines(html: String): List<String> {
        val text = stripTags(decode(stripTags(html)))
        return text.lines().map { it.replace(SPACES, " ").trim() }.filter(String::isNotEmpty)
    }

    /** [html] as one line of plain text, or `null` when nothing is left. */
    fun line(html: String): String? = lines(html).joinToString(" ").takeIf(String::isNotEmpty)

    /** [html] as plain text whose lines are kept, or `null` when nothing is left. */
    fun text(html: String): String? = lines(html).joinToString("\n").takeIf(String::isNotEmpty)

    private fun stripTags(html: String): String =
        html.replace("\r\n", "\n").replace('\r', '\n').replace(LINE_BREAK, "\n").replace(TAG, "")

    private fun decode(text: String): String = ENTITY.replace(text) { match ->
        val name = match.groupValues[1]
        val decoded = when {
            name.startsWith("#x") || name.startsWith("#X") -> codePoint(name.drop(2).toIntOrNull(HEX))
            name.startsWith("#") -> codePoint(name.drop(1).toIntOrNull())
            else -> NAMED[name]
        }
        decoded ?: match.value
    }

    private fun codePoint(value: Int?): String? =
        value?.takeIf { Character.isValidCodePoint(it) && it != 0 }?.let { String(Character.toChars(it)) }
}

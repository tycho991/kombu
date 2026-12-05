package io.github.tycho991.kombu.recipeimport

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Recognises a shared text that is a link to a web page (spec recipe-import "Shared link", design D2).
 *
 * The share target, the recipe search field and the clipboard all use this object, so they agree on what a link is.
 * A text counts as a link when, without surrounding blank space, it is a single `http` or `https` address, or at most
 * two non-blank lines of which one is such an address and the other contains none, as browsers share a page's title
 * and address. Any other text, such as a recipe card that mentions a link in its notes, is not a link. The object is
 * stateless and thread-safe, and never throws.
 */
public object SharedLink {
    private const val MAX_LINES = 2
    private val WHITESPACE = Regex("""\s""")
    private val ANY_LINK = Regex("""(?i)\bhttps?://""")

    /** The scheme followed directly by a host; OkHttp alone would also read `https:///pfad` as the host `pfad`. */
    private val WITH_HOST = Regex("""(?i)^https?://[^/\\]""")
    private const val TRAILING_PUNCTUATION = ".,;:!?\"'»«“”‘’>"
    private const val LEADING_PUNCTUATION = "\"'«»“”‘’<("

    /** The address [text] links to by the rule above, without trailing punctuation; `null` when it is not a link. */
    public fun find(text: String): String? {
        val lines = text.lines().map(String::trim).filter(String::isNotEmpty)
        if (lines.size > MAX_LINES) return null
        val linkIndex = lines.indexOfFirst { linkOf(it) != null }
        val otherLines = lines.filterIndexed { index, _ -> index != linkIndex }
        return lines.getOrNull(linkIndex)?.takeIf { otherLines.none(ANY_LINK::containsMatchIn) }?.let(::linkOf)
    }

    /**
     * The address when [text] is a single address and nothing else (design D6 and D7), as in the search field, where
     * a link with more text around it is a search and not a link; `null` otherwise.
     */
    public fun alone(text: String): String? = linkOf(text.trim())

    /** The `http(s)` address that [line] consists of, or `null` when the line is anything else. */
    private fun linkOf(line: String): String? =
        line.takeUnless(WHITESPACE::containsMatchIn)?.let(::stripPunctuation)?.takeIf(::isWebAddress)

    /**
     * Whether [address] is an absolute `http(s)` address with a host, parsed leniently as browsers and the page client
     * do: hosts with umlauts or underscores and unescaped characters such as `[]` in the query are accepted. A broken
     * escape such as `%zz` is accepted too and left to the page client.
     */
    private fun isWebAddress(address: String): Boolean =
        WITH_HOST.containsMatchIn(address) && address.toHttpUrlOrNull() != null

    /** [token] without quotes and brackets around it, and without punctuation that ends the sentence it is in. */
    private fun stripPunctuation(token: String): String {
        var result = token.trimStart { it in LEADING_PUNCTUATION }
        while (result.isNotEmpty()) {
            val last = result.last()
            result = when {
                last in TRAILING_PUNCTUATION -> result.dropLast(1)
                last == ')' && result.count { it == '(' } < result.count { it == ')' } -> result.dropLast(1)
                else -> return result
            }
        }
        return result
    }
}

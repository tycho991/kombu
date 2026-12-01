package io.github.tycho991.kombu.shoppingcatalog

import java.util.Locale

/** Splits a name into words at every character that is not a letter or a digit (design D3). */
private val WORD_SEPARATOR = Regex("""[^\p{L}\p{N}]+""")

/** [name] as names are compared: trimmed and in lower case, so `Milch` and ` milch ` are equal (design D3). */
internal fun normalized(name: String): String = name.trim().lowercase(Locale.ROOT)

/** The words of [name], normalized, in their order; `Bio-Milch` gives `bio` and `milch`. */
internal fun words(name: String): List<String> = normalized(name).split(WORD_SEPARATOR).filter { it.isNotEmpty() }

/** The key a spelling is found by: its words joined by single spaces, so `WC-Reiniger` and `wc reiniger` are equal. */
internal fun key(name: String): String = words(name).joinToString(" ")

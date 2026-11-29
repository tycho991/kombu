package io.github.tycho991.kombu.recipeimport

import io.github.tycho991.kombu.cookbookclient.RecipeTime
import io.github.tycho991.kombu.durationparser.StepDurations
import kotlin.time.Duration.Companion.minutes

/** The fields of a card's metadata line (design D3). */
internal data class Metadata(
    val servings: Int? = null,
    val category: String? = null,
    val keywords: List<String> = emptyList(),
    val prepTime: RecipeTime? = null,
    val cookTime: RecipeTime? = null,
    val totalTime: RecipeTime? = null,
) {
    companion object {
        private val SERVINGS = setOf("portionen", "servings")
        private val CATEGORY = setOf("kategorie", "category")
        private val KEYWORDS = setOf("stichwörter", "schlagwörter", "keywords", "tags")
        private val PREP = setOf("vorbereitung", "prep", "preparation")
        private val COOK = setOf("zubereitung", "kochzeit", "cook", "cooking")
        private val TOTAL = setOf("gesamt", "gesamtzeit", "total")
        private val NUMBER = Regex("""\d+""")
        private const val SECONDS_PER_MINUTE = 60

        /**
         * Splits a [description] that starts with a metadata line in square brackets into the metadata and the
         * text after the bracket; a description without such a line is returned unchanged with empty metadata.
         */
        fun split(description: String): Pair<Metadata, String> {
            val end = description.indexOf(']')
            if (!description.startsWith('[') || end < 0) return Metadata() to description
            val fields = description.substring(1, end).split('·').mapNotNull(::field).toMap()
            fun value(keys: Set<String>): String? = fields.entries.firstOrNull { it.key in keys }?.value
            val metadata = Metadata(
                servings = value(SERVINGS)?.let { NUMBER.find(it)?.value?.toIntOrNull() }?.takeIf { it >= 1 },
                category = value(CATEGORY)?.takeIf(String::isNotBlank),
                keywords = value(KEYWORDS).orEmpty().split(',').map(String::trim).filter(String::isNotEmpty).distinct(),
                prepTime = value(PREP)?.let(::time),
                cookTime = value(COOK)?.let(::time),
                totalTime = value(TOTAL)?.let(::time),
            )
            return metadata to description.substring(end + 1).trim()
        }

        /** A `key: value` part as lowercase key without trailing dot and trimmed value, or `null` without colon. */
        private fun field(part: String): Pair<String, String>? {
            val colon = part.indexOf(':')
            if (colon < 0) return null
            val key = part.take(colon).trim().trimEnd('.').lowercase()
            return key to part.drop(colon + 1).trim()
        }

        /** The first duration in [text], in whole minutes and at least one; `null` when there is none. */
        private fun time(text: String): RecipeTime? = StepDurations.find(text).firstOrNull()?.let { found ->
            val seconds = found.min.inWholeSeconds
            val minutes = ((seconds + SECONDS_PER_MINUTE / 2) / SECONDS_PER_MINUTE).coerceAtLeast(1)
            RecipeTime.Known(minutes.minutes)
        }
    }
}

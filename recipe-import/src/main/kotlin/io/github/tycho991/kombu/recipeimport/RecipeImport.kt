package io.github.tycho991.kombu.recipeimport

import io.github.tycho991.kombu.cookbookclient.RecipeValues

/** What an import could not take over; the editor tells the user (spec "Import notes in the editor"). */
public enum class ImportNote {
    /** No servings were found; the field stays empty. */
    SERVINGS_MISSING,

    /** The card's notes section had text, which is not imported. */
    NOTES_LEFT_OUT,

    /** Neither ingredients nor steps were found. */
    LITTLE_FOUND,

    /** The recipe was too long to pass on whole: its description or its last steps or ingredient lines are missing. */
    SHORTENED,
}

/**
 * A recipe read from shared text or a recipe page: the [values] for the editor and the [notes] on what could not be
 * taken over. A recipe page may also name an image, whose `http(s)` address is [imageUrl]; shared text never does.
 * Nothing is stored; the user reviews the draft in the editor first.
 */
public data class ImportedRecipe(val values: RecipeValues, val notes: Set<ImportNote>, val imageUrl: String? = null)

/**
 * Reads recipe text shared from another app into the fields of a new recipe (spec recipe-import).
 *
 * The primary source is the recipe card of an AI assistant: the name on its first line, a description that starts
 * with a metadata line in square brackets, and the sections `ZUTATEN`/`INGREDIENTS`, `SCHRITTE`/`STEPS` and
 * `NOTIZEN`/`NOTES`. Ingredient lines lose their bullets and are kept as written otherwise; steps lose their numbers,
 * and timer marks such as `⏱ 10 Min.` become `(10 Min.)`; the notes are left out. Any other text falls back to a
 * best-effort reading of name, description, ingredients, steps and servings. The object is stateless and thread-safe,
 * and [parse] never throws.
 */
public object RecipeImport {
    /** The draft for [text]; see the class description for what is read. */
    public fun parse(text: String): ImportedRecipe {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val draft = if (lines.any { Sections.of(it).isRecipeSection }) Card.read(lines) else Fallback.read(lines)
        val servings = draft.servings ?: Servings.find(text)
        val values = RecipeValues(
            name = draft.name.takeIf(String::isNotBlank),
            description = draft.description.takeIf(String::isNotBlank),
            category = draft.metadata.category,
            keywords = draft.metadata.keywords,
            servings = servings,
            prepTime = draft.metadata.prepTime,
            cookTime = draft.metadata.cookTime,
            totalTime = draft.metadata.totalTime,
            ingredients = draft.ingredients,
            steps = draft.steps,
        )
        val notes = buildSet {
            if (servings == null) add(ImportNote.SERVINGS_MISSING)
            if (draft.notesLeftOut) add(ImportNote.NOTES_LEFT_OUT)
            if (draft.ingredients.isEmpty() && draft.steps.isEmpty()) add(ImportNote.LITTLE_FOUND)
        }
        return ImportedRecipe(values, notes)
    }
}

/** What a reader found, before the servings phrase and the notes are settled. */
internal class Draft(
    val name: String,
    val description: String,
    val metadata: Metadata,
    val ingredients: List<String>,
    val steps: List<String>,
    val notesLeftOut: Boolean = false,
) {
    val servings: Int? get() = metadata.servings
}

/** Servings phrases in text without a metadata line (design D4). */
internal object Servings {
    private val PHRASES = listOf(
        Regex("""\b(?:für|for)\s+(\d+)\s+(?:Personen|Portionen|people|persons|servings)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(\d+)\s+(?:Portionen|Personen|servings)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bserves\s+(\d+)\b""", RegexOption.IGNORE_CASE),
    )

    fun find(text: String): Int? = PHRASES.firstNotNullOfOrNull { phrase ->
        phrase.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it >= 1 }
    }
}

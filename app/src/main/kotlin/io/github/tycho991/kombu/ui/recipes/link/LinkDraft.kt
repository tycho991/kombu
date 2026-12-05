package io.github.tycho991.kombu.ui.recipes.link

import io.github.tycho991.kombu.cookbookclient.RemoteRecipe
import io.github.tycho991.kombu.recipeimport.ImportNote
import io.github.tycho991.kombu.recipeimport.ImportedRecipe
import io.github.tycho991.kombu.recipeimport.SharedLink
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.recipes.editor.EditorForm
import io.github.tycho991.kombu.ui.recipes.editor.TimeInput
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.IDN

/**
 * A recipe read from a page, on its way from the link import to the editor (design D4 of recipe-from-link). It
 * travels in the back stack's saved state as compact JSON, see [encode].
 */
@Serializable
data class LinkDraft(
    val form: EditorForm,
    /** The page's image address, which Cookbook downloads when the recipe is stored. */
    val imageUrl: String? = null,
    /** The page the recipe was read from, stored as the recipe's source link. */
    val sourceUrl: String? = null,
    /** The page's host, for the editor's import note. */
    val host: String = "",
    /** The names of the [ImportNote]s. */
    val notes: List<String> = emptyList(),
) {
    /** The import notes; unknown names from an older version are left out. */
    val importNotes: Set<ImportNote>
        get() = notes.mapNotNull { name -> ImportNote.entries.firstOrNull { it.name == name } }.toSet()

    /**
     * This draft as JSON of at most [limit] characters, noted as [ImportNote.SHORTENED] when it had to be cut. A longer
     * draft first loses single fields that are oversized on their own, such as a huge image address; then its
     * description, its last steps and its last ingredient lines, so that the name and the start of the recipe are
     * kept. Each round drops about as much as is over the limit, so few rounds are needed. The [limit] is at least
     * [MIN_LIMIT], which leaves room for the bare draft's notes.
     */
    fun encode(limit: Int = AppLink.MAX_SHARED_LENGTH): String {
        require(limit >= MIN_LIMIT) { "limit $limit is below $MIN_LIMIT" }
        var draft = this
        var text = json.encodeToString(serializer(), draft)
        if (text.length > limit) {
            draft = draft.withShortFields(limit / FIELD_SHARE)
            text = json.encodeToString(serializer(), draft)
        }
        while (text.length > limit && draft.canShrink) {
            draft = draft.shrunk(excess = text.length - limit)
            text = json.encodeToString(serializer(), draft)
        }
        return if (text.length <= limit) text else json.encodeToString(serializer(), draft.bare(limit))
    }

    /**
     * What the new recipe is saved on top of: the image and source link, which the editor does not show, so that
     * Cookbook takes the image over (spec "Image of an imported recipe").
     */
    fun base(): RemoteRecipe = RemoteRecipe(
        JsonObject(
            buildMap {
                imageUrl?.let { put("image", JsonPrimitive(it)) }
                sourceUrl?.let { put("url", JsonPrimitive(it)) }
            },
        ),
    )

    private val canShrink: Boolean
        get() = form.description.isNotEmpty() || form.steps.isNotEmpty() || form.ingredients.isNotEmpty()

    /** This draft with about [excess] characters fewer, cut in the order of [encode], and noted as shortened. */
    private fun shrunk(excess: Int): LinkDraft {
        val cut = when {
            form.description.isNotEmpty() -> {
                form.copy(description = "")
            }

            form.steps.isNotEmpty() -> {
                form.copy(steps = form.steps.dropLast(countFromEnd(form.steps, excess, STEP_SEPARATOR)))
            }

            else -> {
                val lines = form.ingredients.split('\n')
                form.copy(ingredients = lines.dropLast(countFromEnd(lines, excess, LINE_SEPARATOR)).joinToString("\n"))
            }
        }
        return copy(form = cut).noted()
    }

    /**
     * This draft with each field besides description, ingredients and steps at most [most] characters long: the name
     * and category cut, the keywords kept in order as far as their JSON fits, and an image address, source link or raw
     * time text that is longer dropped. The description, ingredients and steps stay for the rounds after.
     */
    private fun withShortFields(most: Int): LinkDraft {
        var keywordLength = 0
        val short = copy(
            form = form.copy(
                name = form.name.takeWhole(most),
                category = form.category.takeWhole(most),
                keywords = form.keywords.filter { keyword ->
                    val length = json.encodeToString(String.serializer(), keyword).length + 1
                    (keywordLength + length <= most).also { fits -> if (fits) keywordLength += length }
                },
                prepTime = form.prepTime.short(most),
                cookTime = form.cookTime.short(most),
                totalTime = form.totalTime.short(most),
            ),
            imageUrl = imageUrl?.takeIf { it.length <= most },
            sourceUrl = sourceUrl?.takeIf { it.length <= most },
        )
        return if (short == this) this else short.noted()
    }

    /**
     * Only the start of the name and the host, the last resort for a draft whose short fields are still over [limit],
     * which takes text that JSON escapes almost throughout. Even escaped as `\uXXXX`, each fits in a quarter.
     */
    private fun bare(limit: Int): LinkDraft = LinkDraft(
        form = EditorForm(name = form.name.takeWhole(limit / BARE_NAME_SHARE)),
        host = host.takeWhole(limit / BARE_NAME_SHARE),
    ).copy(notes = notes).noted()

    private fun noted(): LinkDraft = copy(notes = (notes + ImportNote.SHORTENED.name).distinct())

    /**
     * How many entries at the end of [items] take at least [excess] characters of the JSON together, and at least one.
     * An entry takes its escaped text plus its [separator], so a round drops at most one entry more than needed.
     */
    private fun countFromEnd(items: List<String>, excess: Int, separator: Int): Int {
        var count = 0
        var dropped = 0
        while (count < items.size && dropped < excess) {
            dropped += json.encodeToString(String.serializer(), items[items.size - 1 - count]).length - 2 + separator
            count++
        }
        return count.coerceAtLeast(1)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** The quotes and the comma around a step in the JSON. */
        private const val STEP_SEPARATOR = 3

        /** The escaped line break before an ingredient line in the JSON. */
        private const val LINE_SEPARATOR = 2

        /** The smallest limit [encode] accepts. */
        const val MIN_LIMIT = 100

        /** A single field may take an eighth of the limit before it is dropped or cut. */
        private const val FIELD_SHARE = 8

        /** A bare draft keeps 1/24 of the limit of name and of host: six characters per escaped one, a quarter each. */
        private const val BARE_NAME_SHARE = 24

        /** The draft of [recipe], read from the page at [pageUrl]. */
        fun of(recipe: ImportedRecipe, pageUrl: String): LinkDraft = LinkDraft(
            form = EditorForm.of(recipe.values),
            imageUrl = recipe.imageUrl,
            sourceUrl = recipe.values.sourceUrl,
            host = hostOf(pageUrl),
            notes = recipe.notes.map { it.name },
        )

        /** The draft encoded by [encode], or `null` when [text] is not one. */
        fun decode(text: String): LinkDraft? = try {
            json.decodeFromString(serializer(), text)
        } catch (ignored: SerializationException) {
            // Not a draft of this version; the editor opens empty instead.
            null
        } catch (ignored: IllegalArgumentException) {
            // As above, for JSON of another shape.
            null
        }

        /**
         * The host of [url] without a leading `www.`, parsed as [SharedLink] does and shown with its umlauts, or the
         * whole [url] when it has none.
         */
        fun hostOf(url: String): String = url.toHttpUrlOrNull()?.host?.let(IDN::toUnicode)?.removePrefix("www.") ?: url
    }
}

/** The first [count] characters at most, one fewer when the cut would split a character such as an emoji. */
private fun String.takeWhole(count: Int): String = when {
    length <= count -> this
    count <= 0 -> ""
    this[count - 1].isHighSurrogate() -> take(count - 1)
    else -> take(count)
}

/** This time without its raw page text when that is longer than [most] characters. */
private fun TimeInput.short(most: Int): TimeInput = if ((raw?.length ?: 0) > most) copy(raw = null) else this

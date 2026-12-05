package io.github.tycho991.kombu.ui.recipes.link

import io.github.tycho991.kombu.cookbookclient.RemoteRecipe
import io.github.tycho991.kombu.recipeimport.ImportNote
import io.github.tycho991.kombu.recipeimport.ImportedRecipe
import io.github.tycho991.kombu.recipeimport.SharedLink
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.recipes.editor.EditorForm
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
     * This draft as JSON of at most [limit] characters: a longer draft drops its description first, then its last
     * steps, then its last ingredient lines, so that the name and the start of the recipe are kept, and it gets the
     * note [ImportNote.SHORTENED]. Each round drops about as much as is over the limit, so few rounds are needed.
     */
    fun encode(limit: Int = AppLink.MAX_SHARED_LENGTH): String {
        var draft = this
        var text = json.encodeToString(serializer(), draft)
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
        return copy(form = cut, notes = (notes + ImportNote.SHORTENED.name).distinct())
    }

    /**
     * Only the start of the name and the host, for a page whose other fields alone, such as a huge image address, are
     * over [limit]. Even escaped as `\uXXXX`, the kept name fits within a quarter of the limit.
     */
    private fun bare(limit: Int): LinkDraft = LinkDraft(
        form = EditorForm(name = form.name.take(limit / BARE_NAME_SHARE)),
        host = host.take(limit / BARE_NAME_SHARE),
        notes = (notes + ImportNote.SHORTENED.name).distinct(),
    )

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

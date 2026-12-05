package io.github.tycho991.kombu.ui.recipes.link

import io.github.tycho991.kombu.cookbookclient.RemoteRecipe
import io.github.tycho991.kombu.recipeimport.ImportNote
import io.github.tycho991.kombu.recipeimport.ImportedRecipe
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.recipes.editor.EditorForm
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import java.net.URISyntaxException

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
     * steps, then its last ingredient lines, so that the name and the start of the recipe are kept.
     */
    fun encode(limit: Int = AppLink.MAX_SHARED_LENGTH): String {
        var draft = this
        var text = json.encodeToString(serializer(), draft)
        while (text.length > limit && draft.canShrink) {
            draft = draft.shrunk()
            text = json.encodeToString(serializer(), draft)
        }
        return text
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

    private fun shrunk(): LinkDraft = when {
        form.description.isNotEmpty() -> copy(form = form.copy(description = ""))
        form.steps.isNotEmpty() -> copy(form = form.copy(steps = form.steps.dropLast(1)))
        else -> copy(form = form.copy(ingredients = form.ingredients.substringBeforeLast('\n', "")))
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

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

        /** The host of [url] without a leading `www.`, or the whole [url] when it has none. */
        fun hostOf(url: String): String = try {
            URI(url).host?.removePrefix("www.")
        } catch (ignored: URISyntaxException) {
            // The address came from SharedLink and parsed there; this is only a guard.
            null
        } ?: url
    }
}

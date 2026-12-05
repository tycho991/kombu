package io.github.tycho991.kombu.ui.recipes.editor

import androidx.lifecycle.SavedStateHandle
import io.github.tycho991.kombu.cookbookclient.RecipeFields
import io.github.tycho991.kombu.data.recipes.RecipeState
import io.github.tycho991.kombu.recipeimport.ImportNote
import io.github.tycho991.kombu.recipeimport.RecipePage
import io.github.tycho991.kombu.ui.MainDispatcherRule
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.recipes.link.LinkDraft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/**
 * Task 3.3 of recipe-from-link: the editor opens from a page's draft and saves its image and source link (spec
 * recipe-import "Recipe from schema.org data", "Image of an imported recipe", "Import note for a link"). The page is
 * invented.
 */
@RunWith(RobolectricTestRunner::class)
class LinkDraftEditorTest {
    @get:Rule(order = 0)
    val main = MainDispatcherRule()

    private lateinit var app: TestApp
    private val pageUrl = "https://www.example.org/rezepte/linsensuppe"

    @Before
    fun setUp() {
        app = TestApp()
    }

    @After
    fun tearDown() {
        app.close()
    }

    /** The draft of a page whose recipe has [extra] members besides name, ingredients and steps. */
    private fun draft(extra: String = ""): String {
        val html = """<script type="application/ld+json">{"@type": "Recipe", "name": "Linsensuppe",
            "recipeIngredient": ["200 g rote Linsen", "1 Zwiebel", "2 Karotten", "1 l Gemüsebrühe", "1 TL Kreuzkümmel"],
            "recipeInstructions": ["Würfeln.", "Kochen.", "Abschmecken."] $extra}</script>"""
        return LinkDraft.of(checkNotNull(RecipePage.read(html, pageUrl)), pageUrl).encode()
    }

    private fun editor(linkDraft: String?, saved: SavedStateHandle = SavedStateHandle()) =
        main.track(RecipeEditorViewModel(null, app.recipes, saved, Locale.GERMAN, linkDraft = linkDraft))

    private suspend fun RecipeEditorViewModel.loaded(): EditorUiState = state.first { !it.loading }

    @Test
    fun aPageDraftOpensWithItsFieldsAndTheHostNote() = runTest {
        val state = editor(draft()).loaded()

        assertTrue(state.isNew)
        assertTrue(state.imported)
        assertEquals("example.org", state.importedFrom)
        assertEquals("Linsensuppe", state.form.name)
        assertEquals(
            "200 g rote Linsen\n1 Zwiebel\n2 Karotten\n1 l Gemüsebrühe\n1 TL Kreuzkümmel",
            state.form.ingredients,
        )
        assertEquals(listOf("Würfeln.", "Kochen.", "Abschmecken."), state.form.steps)
        assertEquals(setOf(ImportNote.SERVINGS_MISSING), state.importNotes)
        assertEquals("", state.form.servings)
    }

    @Test
    fun aRecreatedEditorKeepsTheDraft() = runTest {
        val saved = SavedStateHandle()
        editor(draft(), saved).loaded()

        val again = editor(draft(), saved).loaded()

        assertEquals("Linsensuppe", again.form.name)
        assertEquals("example.org", again.importedFrom)
    }

    @Test
    fun savingStoresTheImageAndTheSourceLink() = runTest {
        val editor = editor(draft(""", "image": {"@type": "ImageObject", "url": "https://example.org/bilder/l.jpg"}"""))
        editor.loaded()

        editor.save()

        assertTrue(editor.state.first { it.finished }.finished)
        val created = app.recipes.recipes().first().single()
        assertEquals(RecipeState.CREATED, created.state)
        val json = checkNotNull(created.shown).json
        assertEquals(JsonPrimitive("https://example.org/bilder/l.jpg"), json["image"])
        assertEquals(JsonPrimitive(pageUrl), json["url"])
        assertEquals("Linsensuppe", RecipeFields.read(checkNotNull(created.shown)).name)
    }

    @Test
    fun withoutAnImageTheRecipeIsSavedWithoutOne() = runTest {
        val editor = editor(draft())
        editor.loaded()

        editor.save()

        editor.state.first { it.finished }
        val json = checkNotNull(app.recipes.recipes().first().single().shown).json
        assertNull(json["image"])
        assertEquals(JsonPrimitive(pageUrl), json["url"])
    }

    @Test
    fun cancellingStoresNothing() = runTest {
        val editor = editor(draft())
        editor.loaded()

        editor.discard()

        assertTrue(editor.state.first { it.finished }.finished)
        assertEquals(emptyList<Any>(), app.recipes.recipes().first())
    }

    @Test
    fun theNameCheckStillRefusesATakenName() = runTest {
        app.insert("""{"name":"Linsensuppe"}""")
        val editor = editor(draft())
        editor.loaded()

        editor.save()

        assertEquals(setOf(FormError.NAME_TAKEN), editor.state.first { it.errors.isNotEmpty() }.errors)
        assertEquals(1, app.recipes.recipes().first().size)
    }

    @Test
    fun anUnreadableDraftOpensAnEmptyNewRecipe() = runTest {
        val state = editor("not a draft").loaded()

        assertFalse(state.imported)
        assertEquals(EditorForm(), state.form)
    }

    @Test
    fun aLongDraftIsCutToTheSavedStateLimitDescriptionFirst() {
        val step = "rühren ".repeat(10).trim()
        val long = LinkDraft(
            form = EditorForm(
                name = "Linsensuppe",
                description = "Sehr lang. ".repeat(500),
                ingredients = "200 g rote Linsen",
                steps = (1..400).map { "Schritt $it: $step" },
            ),
            host = "example.org",
        )

        val text = long.encode()
        val cut = checkNotNull(LinkDraft.decode(text))

        assertTrue(text.length <= AppLink.MAX_SHARED_LENGTH)
        assertEquals("", cut.form.description)
        assertEquals("Linsensuppe", cut.form.name)
        assertEquals("200 g rote Linsen", cut.form.ingredients)
        assertEquals("Schritt 1: $step", cut.form.steps.first())
        assertTrue(cut.form.steps.size in 1 until 400)
        assertEquals(setOf(ImportNote.SHORTENED), cut.importNotes)
        assertTrue("the cut keeps close to the limit", text.length > AppLink.MAX_SHARED_LENGTH - step.length * 2)
    }

    @Test
    fun aDraftOfManyLinesIsCutInFewRoundsDownToItsName() {
        val lines = (1..50_000).joinToString("\n") { "$it g Linsen" }
        val huge = LinkDraft(EditorForm(name = "Linsensuppe", ingredients = lines, steps = List(50_000) { "Rühren." }))

        val cut = checkNotNull(LinkDraft.decode(huge.encode()))

        assertEquals("Linsensuppe", cut.form.name)
        assertEquals(emptyList<String>(), cut.form.steps)
        assertTrue(cut.form.ingredients.startsWith("1 g Linsen\n2 g Linsen"))
        assertEquals(setOf(ImportNote.SHORTENED), cut.importNotes)
    }

    @Test
    fun cuttingIngredientsKeepsTheLineBreaksOfTheLinesKept() {
        val lines = (1..4_000).joinToString("\r\n") { "$it g Linsen" }
        val draft = LinkDraft(EditorForm(name = "Linsensuppe", ingredients = lines))

        val cut = checkNotNull(LinkDraft.decode(draft.encode()))

        assertTrue(cut.form.ingredients.startsWith("1 g Linsen\r\n2 g Linsen\r\n"))
        assertTrue(lines.startsWith(cut.form.ingredients))
    }

    @Test
    fun anOversizedFieldIsDroppedOrCutAndTheRecipeKept() {
        val huge = LinkDraft(
            form = EditorForm(
                name = "Linsensuppe ".repeat(5_000),
                ingredients = "200 g rote Linsen",
                steps = listOf("Kochen."),
            ),
            imageUrl = "https://example.org/" + "b".repeat(30_000),
            sourceUrl = pageUrl,
            host = "example.org",
        )

        val text = huge.encode()
        val cut = checkNotNull(LinkDraft.decode(text))

        assertTrue(text.length <= AppLink.MAX_SHARED_LENGTH)
        assertTrue(cut.form.name.startsWith("Linsensuppe Linsensuppe"))
        assertTrue(cut.form.name.length < 5_000)
        assertEquals("200 g rote Linsen", cut.form.ingredients)
        assertEquals(listOf("Kochen."), cut.form.steps)
        assertNull(cut.imageUrl)
        assertEquals(pageUrl, cut.sourceUrl)
        assertEquals(setOf(ImportNote.SHORTENED), cut.importNotes)
    }

    @Test
    fun aHugeRawTimeIsDroppedAndTheRecipeKept() {
        val form = EditorForm(
            name = "Linsensuppe",
            prepTime = TimeInput(raw = "x".repeat(25_000)),
            cookTime = TimeInput(raw = "etwa 20 Minuten"),
            ingredients = "200 g rote Linsen",
            keywords = listOf("Suppe") + List(1_000) { "Stichwort$it" },
        )

        val cut = checkNotNull(LinkDraft.decode(LinkDraft(form).encode()))

        assertNull(cut.form.prepTime.raw)
        assertEquals("etwa 20 Minuten", cut.form.cookTime.raw)
        assertEquals("200 g rote Linsen", cut.form.ingredients)
        assertEquals("Suppe", cut.form.keywords.first())
        assertTrue(cut.form.keywords.size in 2 until 1_001)
    }

    @Test
    fun theSmallestLimitIsKeptAndASmallerOneRefused() {
        val draft = LinkDraft(EditorForm(name = "x".repeat(1_000)), host = "example.org")

        val text = draft.encode(limit = LinkDraft.MIN_LIMIT)

        assertTrue(text.length <= LinkDraft.MIN_LIMIT)
        assertTrue(checkNotNull(LinkDraft.decode(text)).form.name.startsWith("x"))
        assertThrows(IllegalArgumentException::class.java) { draft.encode(limit = LinkDraft.MIN_LIMIT - 1) }
    }

    @Test
    fun aLongKeywordIsSkippedAndTheShortOnesKept() {
        val form = EditorForm(
            name = "Linsensuppe",
            keywords = listOf("x".repeat(3_000), "Suppe", "vegan"),
            ingredients = "200 g rote Linsen\n".repeat(1_500),
        )

        val cut = checkNotNull(LinkDraft.decode(LinkDraft(form).encode()))

        assertEquals(listOf("Suppe", "vegan"), cut.form.keywords)
    }

    @Test
    fun aNameIsCutWithoutSplittingACharacter() {
        val form = EditorForm(name = "a" + "🍲".repeat(3_000))
        val huge = LinkDraft(form, imageUrl = "https://example.org/" + "b".repeat(30_000))

        val name = checkNotNull(LinkDraft.decode(huge.encode())).form.name

        assertTrue(name.length in 1..2_500)
        assertTrue(name.last().isLowSurrogate())
    }

    @Test
    fun aDraftOfEscapedTextThroughoutKeepsOnlyTheStartOfItsName() {
        val escaped = "\u0001".repeat(3_000)
        val huge = LinkDraft(EditorForm(name = escaped, category = escaped), host = "example.org")

        val text = huge.encode()
        val bare = checkNotNull(LinkDraft.decode(text))

        assertTrue(text.length <= AppLink.MAX_SHARED_LENGTH)
        assertTrue(bare.form.name.length in 1..AppLink.MAX_SHARED_LENGTH / 24)
        assertEquals("", bare.form.category)
        assertEquals("example.org", bare.host)
        assertEquals(setOf(ImportNote.SHORTENED), bare.importNotes)
    }

    @Test
    fun aShortenedDraftSaysSoInTheEditor() = runTest {
        val form = EditorForm(name = "Linsensuppe", description = "Sehr lang. ".repeat(3_000))
        val long = LinkDraft(form, host = "example.org")

        val state = editor(long.encode()).loaded()

        assertEquals("", state.form.description)
        assertEquals(setOf(ImportNote.SHORTENED), state.importNotes)
    }

    @Test
    fun aShortDraftIsKeptWhole() {
        val short = LinkDraft(form = EditorForm(name = "Linsensuppe", description = "Kurz."), host = "example.org")

        assertEquals(short, LinkDraft.decode(short.encode()))
        assertEquals(emptySet<ImportNote>(), short.importNotes)
    }
}

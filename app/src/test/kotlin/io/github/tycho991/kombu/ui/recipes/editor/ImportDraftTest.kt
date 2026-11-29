package io.github.tycho991.kombu.ui.recipes.editor

import android.content.Intent
import androidx.lifecycle.SavedStateHandle
import io.github.tycho991.kombu.cookbookclient.RecipeFields
import io.github.tycho991.kombu.data.recipes.RecipeState
import io.github.tycho991.kombu.recipeimport.ImportNote
import io.github.tycho991.kombu.timers.AndroidTimerSystem
import io.github.tycho991.kombu.ui.TestApp
import io.github.tycho991.kombu.ui.navigation.AppLink
import io.github.tycho991.kombu.ui.navigation.appLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/** Tasks 2.1 and 2.2 of recipe-share-import: shared text becomes a link and a draft in the editor. */
// Dispatchers.setMain and UnconfinedTestDispatcher are the standard way to test viewModelScope.
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ImportDraftTest {
    private lateinit var app: TestApp

    /** An invented card shaped like the household's assistant cards. */
    private val card = """
        Linsensuppe mit Zitrone

        [Portionen: 4 · Kategorie: Suppe & Eintopf · Stichwörter: vegan, linsen · Vorbereitung: 10 Min. · Gesamt: 40 Min.] Kräftig und schnell.

        ZUTATEN
        • 200 g Linsen, rot
        • 1000 g Wasser, zum Kochen

        SCHRITTE
        1. 200 g Linsen, rot in 1000 g Wasser, zum Kochen garen. ⏱ 20 Min.

        NOTIZEN
        Mit Brot servieren.
    """.trimIndent()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        app = TestApp()
    }

    @After
    fun tearDown() {
        app.close()
        Dispatchers.resetMain()
    }

    private fun editor(saved: SavedStateHandle = SavedStateHandle(), text: String? = card) =
        RecipeEditorViewModel(null, app.recipes, saved, Locale.GERMAN, text)

    private suspend fun RecipeEditorViewModel.loaded(): EditorUiState = state.first { !it.loading }

    // 2.1: links from intents

    @Test
    fun aSharedTextBecomesAnImportLinkCutAtTheLimit() {
        fun send(text: String?) = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)

        assertEquals(AppLink.Import(card), send(card).appLink())
        assertNull(send("   ").appLink())
        assertNull(send(null).appLink())
        val long = "x".repeat(AppLink.MAX_SHARED_LENGTH + 500)
        assertEquals(AppLink.MAX_SHARED_LENGTH, (send(long).appLink() as AppLink.Import).text.length)
    }

    @Test
    fun aTimerIntentStillBecomesACookingLink() {
        val intent = Intent()
            .putExtra(AndroidTimerSystem.EXTRA_LOCAL_ID, 3L)
            .putExtra(AndroidTimerSystem.EXTRA_STEP, 2)

        assertEquals(AppLink.Cooking(3, 2), intent.appLink())
        assertNull(Intent(Intent.ACTION_MAIN).appLink())
    }

    // 2.2: the editor starts from the draft

    @Test
    fun theEditorStartsFromTheDraftWithItsNotes() = runTest {
        val state = editor().loaded()

        assertTrue(state.isNew)
        assertTrue(state.imported)
        assertEquals("Linsensuppe mit Zitrone", state.form.name)
        assertEquals("Kräftig und schnell.", state.form.description)
        assertEquals("Suppe & Eintopf", state.form.category)
        assertEquals(listOf("vegan", "linsen"), state.form.keywords)
        assertEquals("4", state.form.servings)
        assertEquals("200 g Linsen, rot\n1000 g Wasser, zum Kochen", state.form.ingredients)
        assertEquals(listOf("200 g Linsen, rot in 1000 g Wasser, zum Kochen garen. (20 Min.)"), state.form.steps)
        assertEquals(setOf(ImportNote.NOTES_LEFT_OUT), state.importNotes)
        assertTrue(state.hasChanges)
    }

    @Test
    fun aRecreatedEditorKeepsTheDraftAndItsNotes() = runTest {
        val saved = SavedStateHandle()
        editor(saved).loaded()

        val again = editor(saved).loaded()

        assertEquals("Linsensuppe mit Zitrone", again.form.name)
        assertEquals(setOf(ImportNote.NOTES_LEFT_OUT), again.importNotes)
    }

    @Test
    fun savingCreatesANewRecipeWithTheCardsFields() = runTest {
        val editor = editor()
        editor.loaded()

        editor.save()

        assertTrue(editor.state.first { it.finished }.finished)
        val created = app.recipes.recipes().first().single()
        assertEquals(RecipeState.CREATED, created.state)
        val values = RecipeFields.read(checkNotNull(created.shown))
        assertEquals("Linsensuppe mit Zitrone", values.name)
        assertEquals(4, values.servings)
        assertEquals(listOf("vegan", "linsen"), values.keywords)
        assertEquals(listOf("200 g Linsen, rot in 1000 g Wasser, zum Kochen garen. (20 Min.)"), values.steps)
    }

    @Test
    fun discardingCreatesNothing() = runTest {
        val editor = editor()
        editor.loaded()

        editor.discard()

        assertTrue(editor.state.first { it.finished }.finished)
        assertTrue(app.recipes.recipes().first().isEmpty())
    }

    @Test
    fun aRecipeTypedInHasNoImportNotes() = runTest {
        val state = editor(text = null).loaded()

        assertTrue(state.importNotes.isEmpty())
        assertFalse(state.imported)
        assertEquals("", state.form.name)
    }

    @Test
    fun aPlainSentenceGivesAFewFieldsAndSaysSo() = runTest {
        val state = editor(text = "Schau dir das an!").loaded()

        assertEquals("Schau dir das an!", state.form.name)
        assertEquals(setOf(ImportNote.SERVINGS_MISSING, ImportNote.LITTLE_FOUND), state.importNotes)
    }
}

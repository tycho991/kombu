package io.github.tycho991.kombu.ui.recipes.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.tycho991.kombu.recipeimport.ImportNote
import io.github.tycho991.kombu.ui.theme.KombuTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Task 2.3 of recipe-share-import: the import notes above the editor's fields (spec "Import notes in the editor"). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h3000dp")
class ImportNotesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val draft = EditorForm(name = "Linsensuppe", ingredients = "200 g Linsen")

    private fun show(imported: Boolean, notes: Set<ImportNote> = emptySet()) {
        val state = EditorUiState(loading = false, isNew = true, form = draft, imported = imported, importNotes = notes)
        composeRule.setContent { KombuTheme { RecipeEditorScreen(state) } }
    }

    private fun shows(vararg texts: String) = texts.forEach { composeRule.onNodeWithText(it).assertIsDisplayed() }

    private fun absent(vararg texts: String) = texts.forEach { composeRule.onNodeWithText(it).assertDoesNotExist() }

    @Test
    @Config(qualifiers = "+en")
    fun everyNoteOfAnImportIsShownInEnglish() {
        show(imported = true, notes = ImportNote.entries.toSet())

        shows(
            "Imported from shared text. Check the fields before saving.",
            "No servings found.",
            "The notes were not imported.",
            "Little was recognised in the shared text.",
        )
    }

    @Test
    @Config(qualifiers = "+de")
    fun everyNoteOfAnImportIsShownInGerman() {
        show(imported = true, notes = ImportNote.entries.toSet())

        shows(
            "Aus geteiltem Text übernommen. Prüfe die Felder vor dem Speichern.",
            "Keine Portionen gefunden.",
            "Die Notizen wurden nicht übernommen.",
            "Im geteilten Text wurde wenig erkannt.",
        )
    }

    @Test
    @Config(qualifiers = "+en")
    fun aCompleteCardShowsOnlyTheRequestToCheck() {
        show(imported = true)

        shows("Imported from shared text. Check the fields before saving.")
        absent("No servings found.", "The notes were not imported.", "Little was recognised in the shared text.")
    }

    @Test
    @Config(qualifiers = "+en")
    fun aRecipeTypedInShowsNoImportNote() {
        show(imported = false)

        absent("Imported from shared text. Check the fields before saving.")
    }
}

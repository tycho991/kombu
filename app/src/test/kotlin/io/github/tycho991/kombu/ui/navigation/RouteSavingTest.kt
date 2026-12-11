package io.github.tycho991.kombu.ui.navigation

import androidx.savedstate.serialization.decodeFromSavedState
import androidx.savedstate.serialization.encodeToSavedState
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Task 1.2 of outside-link-guards: an editor key saved by a version without [Route.RecipeEditor.attempt] still restores
 * (design D3). The back stack is saved in the same saved-state format.
 */
@RunWith(RobolectricTestRunner::class)
class RouteSavingTest {
    /** The editor key as versions before outside-link-guards saved it. */
    @Serializable
    @SerialName(EDITOR_NAME)
    private data class EditorBeforeAttempt(
        val localId: Long? = null,
        val sharedText: String? = null,
        val linkDraft: String? = null,
    )

    @Test
    fun anEditorSavedWithoutAttemptRestoresWithTheEmptyOne() {
        assertEquals(EDITOR_NAME, Route.RecipeEditor.serializer().descriptor.serialName)
        val saved = encodeToSavedState(EditorBeforeAttempt.serializer(), EditorBeforeAttempt(sharedText = "Suppe"))

        val restored = decodeFromSavedState(Route.RecipeEditor.serializer(), saved)

        assertEquals(Route.RecipeEditor(sharedText = "Suppe"), restored)
        assertEquals("", restored.attempt)
    }

    @Test
    fun anEditorWithAttemptRestoresIt() {
        val key = Route.RecipeEditor(linkDraft = "{}", attempt = "a1")

        val restored = decodeFromSavedState(
            Route.RecipeEditor.serializer(),
            encodeToSavedState(Route.RecipeEditor.serializer(), key),
        )

        assertEquals(key, restored)
    }

    private companion object {
        const val EDITOR_NAME = "io.github.tycho991.kombu.ui.navigation.Route.RecipeEditor"
    }
}
